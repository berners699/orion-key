"use client"

import { useEffect, useRef, useState, type FormEvent } from "react"
import { Copy, Download } from "lucide-react"
import { toast } from "sonner"
import { copyText } from "@/lib/clipboard"
import { cardKeyConfigurationApi } from "@/services/api"
import type { CardKeyListItem, CardLicenseType, PaginatedData } from "@/types"


export const CARD_LICENSE_TYPES = {
  T01: { label: "体验卡", validity: "1 小时" },
  D01: { label: "天卡", validity: "24 小时" },
  W07: { label: "周卡", validity: "7 天" },
  M30: { label: "月卡", validity: "30 天" },
  Q90: { label: "季卡", validity: "90 天" },
  Y365: { label: "年卡", validity: "365 天" },
  PER: { label: "永久卡", validity: "永久有效" },
  CNT: { label: "次数卡", validity: "无时间限制" },
} satisfies Record<CardLicenseType, { label: string; validity: string }>

export const CARD_LICENSE_GENERATION_FORM = "product-card-license-generation"

export function inferCardLicenseType(title: string) {
  const name = title.trim()
  if (name === "日卡") return "D01"
  return (Object.keys(CARD_LICENSE_TYPES) as CardLicenseType[]).find(
    type => CARD_LICENSE_TYPES[type].label === name
  )
}

const input = "h-10 w-full rounded-lg border border-input bg-background px-3 text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-ring disabled:opacity-70"
const secondary = "inline-flex items-center justify-center gap-1.5 rounded-lg border border-input px-2 py-1.5 text-xs font-medium text-foreground hover:bg-accent disabled:opacity-50"
const statuses = { ISSUED: "已发放", INVALID: "已作废", INACTIVE: "已失效" }

function formatDate(value?: string | null) {
  return value ? new Date(value).toLocaleString("zh-CN") : "—"
}

function displayValidity(card: { card_type?: CardLicenseType; duration_minutes?: number | null }) {
  if (!card.card_type) return "—"
  if (card.card_type === "T01" && card.duration_minutes != null && card.duration_minutes !== 60) {
    return `${card.duration_minutes} 分钟`
  }
  return CARD_LICENSE_TYPES[card.card_type].validity
}

async function copyCodes(value: string) {
  try {
    await copyText(value)
    toast.success("已复制卡密")
  } catch {
    toast.error("复制失败，可手动选中或使用 TXT 导出")
  }
}

interface Props {
  productId: string
  specId: string | null
  cardType: CardLicenseType
  onGenerated: () => void
  onBusyChange: (busy: boolean) => void
}

export function CardLicenseGenerator({ productId, specId, cardType, onGenerated, onBusyChange }: Props) {
  const settings = useRef<HTMLDetailsElement>(null)
  const [trialMinutes, setTrialMinutes] = useState("60")
  const [limit, setLimit] = useState("")
  const [assignedUser, setAssignedUser] = useState("")
  const [quantity, setQuantity] = useState("1")
  const [busy, setBusy] = useState(false)
  const [managingId, setManagingId] = useState<string | null>(null)
  const [page, setPage] = useState(1)
  const [revision, setRevision] = useState(0)
  const [history, setHistory] = useState<PaginatedData<CardKeyListItem> | null>(null)
  const [historyError, setHistoryError] = useState("")
  const pageSize = 20

  useEffect(() => {
    let active = true
    let loading = false
    async function refresh() {
      if (loading) return
      loading = true
      try {
        const data = await cardKeyConfigurationApi.getKeys(productId, { spec_id: specId, page, page_size: pageSize })
        if (!active) return
        const lastPage = Math.max(1, Math.ceil(data.pagination.total / pageSize))
        if (page > lastPage) {
          setPage(lastPage)
          return
        }
        setHistory(data)
        setHistoryError("")
      } catch (error) {
        if (active) setHistoryError(error instanceof Error ? error.message : "已有卡密加载失败")
      } finally {
        loading = false
      }
    }
    void refresh()
    const timer = window.setInterval(refresh, 5000)
    return () => { active = false; window.clearInterval(timer) }
  }, [productId, specId, page, revision])

  const results = history?.list ?? []
  const codes = results.map(card => card.content).join("\n")

  function loadHistory(nextPage: number) {
    setHistory(null)
    setHistoryError("")
    setPage(nextPage)
    setRevision(value => value + 1)
  }

  async function generate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy || managingId) return
    setBusy(true)
    onBusyChange(true)
    try {
      const generated = await cardKeyConfigurationApi.generate(productId, {
        spec_id: specId,
        card_type: cardType,
        trial_minutes: cardType === "T01" ? Number(trialMinutes) : undefined,
        max_activations: cardType === "CNT" ? Number(limit) : undefined,
        quantity: Number(quantity),
        assigned_user: assignedUser.trim() || undefined,
      })
      setPage(1)
      setRevision(value => value + 1)
      toast.success(`已生成 ${generated.length} 张可激活卡密`)
      onGenerated()
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "生成失败")
    } finally {
      setBusy(false)
      onBusyChange(false)
    }
  }

  async function manageCard(card: CardKeyListItem, action: "invalidate" | "delete") {
    if (busy || managingId) return
    const message = action === "delete"
      ? "永久删除这张卡密？删除后无法恢复，关联订单也无法再查看或导出这张卡密。"
      : "作废这张卡密？作废后客户端将无法使用。"
    if (!window.confirm(message)) return
    setManagingId(card.id)
    onBusyChange(true)
    try {
      await cardKeyConfigurationApi[action](productId, card.id)
      setHistory(current => current && {
        ...current,
        list: action === "delete"
          ? current.list.filter(item => item.id !== card.id)
          : current.list.map(item => item.id === card.id ? { ...item, display_status: "INVALID" } : item),
      })
      setRevision(value => value + 1)
      toast.success(action === "delete" ? "已永久删除卡密" : "已作废卡密")
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "卡密操作失败")
    } finally {
      setManagingId(null)
      onBusyChange(false)
    }
  }

  function exportCodes() {
    const url = URL.createObjectURL(new Blob([codes + "\n"], { type: "text/plain;charset=utf-8" }))
    const link = document.createElement("a")
    link.href = url
    link.download = `card-keys-${cardType}.txt`
    link.click()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  }

  return (
    <div className="space-y-4">
      <form id={CARD_LICENSE_GENERATION_FORM} onSubmit={generate} onInvalidCapture={() => {
        if (settings.current) settings.current.open = true
      }}>
        <details ref={settings} open>
          <summary className="w-fit cursor-pointer text-xs text-muted-foreground hover:text-foreground">生成设置</summary>
          <fieldset disabled={busy} className="mt-3 grid min-w-0 grid-flow-col auto-cols-fr gap-2 sm:gap-3">
            <label className="space-y-1.5 text-xs font-medium">
              <span>{cardType === "T01" ? "有效期（分钟）" : "有效期"}</span>
              {cardType === "T01" ? (
                <input className={input} type="number" min={1} max={2147483647} step={1} required value={trialMinutes} onChange={event => setTrialMinutes(event.target.value)} />
              ) : (
                <input className={input} readOnly value={CARD_LICENSE_TYPES[cardType].validity} />
              )}
            </label>
            <label className="space-y-1.5 text-xs font-medium">
              <span>生成数量</span>
              <input className={input} type="number" min={1} max={500} step={1} required value={quantity} onChange={event => setQuantity(event.target.value)} />
            </label>
            {cardType === "CNT" && (
              <label className="space-y-1.5 text-xs font-medium">
                <span>最大激活次数</span>
                <input className={input} type="number" min={1} max={2147483647} step={1} required value={limit} onChange={event => setLimit(event.target.value)} />
              </label>
            )}
            <label className="min-w-0 space-y-1.5 text-xs font-medium">
              <span>使用人（选填）</span>
              <input className={input} maxLength={255} value={assignedUser} onChange={event => setAssignedUser(event.target.value)} />
            </label>
          </fieldset>
        </details>
      </form>

      {historyError && <p role="alert" className="text-xs text-destructive">{historyError} <button type="button" className="underline" onClick={() => loadHistory(page)}>重试</button></p>}
      {!historyError && <p role="status" className="text-xs text-muted-foreground">
        {!history ? "正在读取已有卡密…" : history.pagination.total === 0 ? "暂无已有卡密" : `共 ${history.pagination.total} 张卡密`}
      </p>}
      {results.length > 0 && (
        <section className="space-y-3 border-t border-border pt-4" aria-label="生成结果">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="text-xs font-semibold">已有卡密</h3>
            <div className="flex flex-wrap gap-2">
              <button type="button" className={secondary} onClick={() => void copyCodes(codes)}><Copy className="size-4" />复制本页卡密</button>
              <button type="button" className={secondary} onClick={exportCodes}><Download className="size-4" />导出 TXT</button>
            </div>
          </div>
          <div className="max-h-72 overflow-y-auto rounded-lg border border-border">
            <table className="w-full text-left text-xs max-md:block md:table-fixed">
              <thead className="bg-muted text-muted-foreground max-md:sr-only md:sticky md:top-0">
                <tr>
                  {["卡密", "使用人", "类型", "有效期", "最大激活次数", "已激活次数", "生成时间", "首次激活时间", "到期时间", "状态", "操作"].map(heading => (
                    <th key={heading} scope="col" className="px-2 py-1.5 font-medium first:w-[24%] last:w-[13%]">{heading}</th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-border max-md:block">
                {results.map(card => (
                  <tr key={card.id} className="max-md:grid max-md:grid-cols-2 max-md:px-1">
                    <td className="min-w-0 px-2 py-1.5 max-md:col-span-2">
                      <div className="flex items-center gap-1">
                        <code className="min-w-0 [overflow-wrap:anywhere]">{card.content}</code>
                        <button type="button" title="复制卡密" aria-label="复制卡密" className="shrink-0 rounded p-1 text-muted-foreground hover:bg-accent hover:text-foreground" onClick={() => void copyCodes(card.content)}><Copy className="size-4" /></button>
                      </div>
                    </td>
                    {[
                      ["使用人", card.assigned_user || "—"],
                      ["类型", card.card_type ? CARD_LICENSE_TYPES[card.card_type].label : "—"],
                      ["有效期", displayValidity(card)],
                      ["最大激活次数", card.card_type ? card.max_activations ?? "不限" : "—"],
                      ["已激活次数", card.activation_count ?? "—"],
                      ["生成时间", formatDate(card.created_at)],
                      ["首次激活时间", formatDate(card.first_activated_at)],
                      ["到期时间", formatDate(card.expires_at)],
                      ["状态", statuses[card.display_status]],
                    ].map(([label, value]) => (
                      <td key={label} className="min-w-0 px-2 py-1.5 [overflow-wrap:anywhere]">
                        <span aria-hidden="true" className="block text-muted-foreground md:hidden">{label}</span>
                        {value}
                      </td>
                    ))}
                    <td className="px-2 py-1.5 max-md:col-span-2">
                      <div className="flex flex-wrap gap-1">
                        <button type="button" className={secondary} disabled={busy || !!managingId || card.display_status === "INVALID"} onClick={() => void manageCard(card, "invalidate")}>作废</button>
                        <button type="button" className={secondary + " text-destructive"} disabled={busy || !!managingId} onClick={() => void manageCard(card, "delete")}>删除</button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
      {history && history.pagination.total > pageSize && (
        <div className="flex items-center justify-end gap-2 text-xs">
          <button type="button" className={secondary} disabled={page === 1} onClick={() => loadHistory(page - 1)}>上一页</button>
          <span>{page} / {Math.ceil(history.pagination.total / pageSize)}</span>
          <button type="button" className={secondary} disabled={page * pageSize >= history.pagination.total} onClick={() => loadHistory(page + 1)}>下一页</button>
        </div>
      )}
    </div>
  )
}
