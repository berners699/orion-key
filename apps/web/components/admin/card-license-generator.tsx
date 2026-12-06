"use client"

import { useRef, useState, type FormEvent } from "react"
import { Copy, Download } from "lucide-react"
import { toast } from "sonner"
import { copyText } from "@/lib/clipboard"
import { adminCardKeyApi } from "@/services/api"
import type { CardLicenseType, GeneratedCardLicense } from "@/types"

export const CARD_LICENSE_CATEGORY = "挂机卡密"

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

const input = "h-10 w-full rounded-lg border border-input bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-ring disabled:opacity-70"
const secondary = "inline-flex items-center justify-center gap-1.5 rounded-lg border border-input px-3 py-2 text-sm font-medium text-foreground hover:bg-accent disabled:opacity-50"
const statuses = { AVAILABLE: "在库", LOCKED: "已锁定", SOLD: "已售出", INVALID: "已作废" }

function formatDate(value?: string | null) {
  return value ? new Date(value).toLocaleString("zh-CN") : "—"
}

function displayValidity(card: GeneratedCardLicense) {
  if (card.card_type === "T01" && card.duration_minutes !== 60) {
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
  const [limit, setLimit] = useState("1")
  const [unlimited, setUnlimited] = useState(false)
  const [quantity, setQuantity] = useState("1")
  const [busy, setBusy] = useState(false)
  const [batches, setBatches] = useState<Record<string, GeneratedCardLicense[]>>({})
  const stockPool = specId ?? ""
  const results = batches[stockPool] ?? []

  const codes = results.map(card => card.card_key).join("\n")

  async function generate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    setBusy(true)
    onBusyChange(true)
    try {
      const generated = await adminCardKeyApi.generate({
        product_id: productId,
        spec_id: specId,
        card_type: cardType,
        trial_minutes: cardType === "T01" ? Number(trialMinutes) : undefined,
        max_activations: unlimited ? undefined : Number(limit),
        unlimited_activations: unlimited,
        quantity: Number(quantity),
      })
      setBatches(previous => ({ ...previous, [stockPool]: [...generated, ...(previous[stockPool] ?? [])] }))
      toast.success(`已生成 ${generated.length} 张卡密并加入库存`)
      onGenerated()
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "生成失败")
    } finally {
      setBusy(false)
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
        <details ref={settings}>
          <summary className="w-fit cursor-pointer text-sm text-muted-foreground hover:text-foreground">生成设置</summary>
          <fieldset disabled={busy} className="mt-3 grid gap-3 sm:grid-cols-2">
            <label className="space-y-1.5 text-sm font-medium">
              <span>{cardType === "T01" ? "有效期（分钟）" : "有效期"}</span>
              {cardType === "T01" ? (
                <input className={input} type="number" min={1} max={2147483647} step={1} required value={trialMinutes} onChange={event => setTrialMinutes(event.target.value)} />
              ) : (
                <input className={input} readOnly value={CARD_LICENSE_TYPES[cardType].validity} />
              )}
            </label>
            <label className="space-y-1.5 text-sm font-medium">
              <span>生成数量</span>
              <input className={input} type="number" min={1} max={500} step={1} required value={quantity} onChange={event => setQuantity(event.target.value)} />
            </label>
            <label className="space-y-1.5 text-sm font-medium">
              <span>最大激活次数</span>
              <input className={input} type="number" min={1} max={2147483647} step={1} required={!unlimited} disabled={unlimited} value={unlimited ? "" : limit} onChange={event => setLimit(event.target.value)} />
            </label>
            <label className="flex items-center gap-2 self-end pb-2 text-sm font-medium">
              <input type="checkbox" className="size-4 accent-primary" checked={unlimited} onChange={event => setUnlimited(event.target.checked)} />
              不限激活次数
            </label>
          </fieldset>
        </details>
      </form>

      {results.length > 0 && (
        <section className="space-y-3 border-t border-border pt-4" aria-label="生成结果">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="text-sm font-semibold">生成结果（{results.length}）</h3>
            <div className="flex flex-wrap gap-2">
              <button type="button" className={secondary} onClick={() => void copyCodes(codes)}><Copy className="size-4" />复制全部卡密</button>
              <button type="button" className={secondary} onClick={exportCodes}><Download className="size-4" />导出 TXT</button>
              <button type="button" className={secondary} onClick={() => setBatches(previous => ({ ...previous, [stockPool]: [] }))}>清空生成结果</button>
            </div>
          </div>
          <div className="max-h-72 overflow-auto rounded-lg border border-border">
            <table className="w-full text-left text-sm">
              <thead className="sticky top-0 whitespace-nowrap bg-muted text-muted-foreground">
                <tr>
                  {["卡密", "类型", "有效期", "最大激活次数", "已激活次数", "生成时间", "首次激活时间", "到期时间", "状态"].map(heading => (
                    <th key={heading} scope="col" className="px-3 py-2 font-medium">{heading}</th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-border whitespace-nowrap">
                {results.map(card => (
                  <tr key={card.id}>
                    <td className="px-3 py-2">
                      <div className="flex items-center gap-2">
                        <code className="text-xs">{card.card_key}</code>
                        <button type="button" title="复制卡密" aria-label="复制卡密" className="rounded p-1 text-muted-foreground hover:bg-accent hover:text-foreground" onClick={() => void copyCodes(card.card_key)}><Copy className="size-4" /></button>
                      </div>
                    </td>
                    <td className="px-3 py-2">{CARD_LICENSE_TYPES[card.card_type].label}</td>
                    <td className="px-3 py-2">{displayValidity(card)}</td>
                    <td className="px-3 py-2">{card.max_activations ?? "不限"}</td>
                    <td className="px-3 py-2">{card.activation_count}</td>
                    <td className="px-3 py-2">{formatDate(card.created_at)}</td>
                    <td className="px-3 py-2">{formatDate(card.first_activated_at)}</td>
                    <td className="px-3 py-2">{formatDate(card.expires_at)}</td>
                    <td className="px-3 py-2">{statuses[card.status]}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </div>
  )
}
