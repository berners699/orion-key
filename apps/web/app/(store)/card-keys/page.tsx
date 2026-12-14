"use client"

import { useEffect, useState, type FormEvent } from "react"
import { KeyRound, Pencil, Plus, Trash2 } from "lucide-react"
import { toast } from "sonner"
import {
  CARD_LICENSE_GENERATION_FORM, CARD_LICENSE_TYPES,
  CardLicenseGenerator, inferCardLicenseType,
} from "@/components/admin/card-license-generator"
import { Modal } from "@/components/ui/modal"
import { cardKeyConfigurationApi } from "@/services/api"
import type { CardKeyConfiguration, CardLicenseType, ProductSpec } from "@/types"

const PAGE_SIZE = 20
const input = "w-full rounded-lg border border-input bg-background px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-ring"
const secondary = "inline-flex items-center gap-2 rounded-lg border border-border px-3 py-2 text-sm hover:bg-accent disabled:opacity-50"
const primary = "inline-flex items-center gap-2 rounded-lg bg-primary px-4 py-2 text-sm font-medium text-primary-foreground hover:opacity-90 disabled:opacity-50"
const rowAction = "inline-flex items-center gap-1.5 text-primary hover:underline disabled:opacity-50"
const types = Object.keys(CARD_LICENSE_TYPES) as CardLicenseType[]

type CardAction = { kind: "form"; product: CardKeyConfiguration | null }
  | { kind: "generate"; product: CardKeyConfiguration }

function typeOf(product: CardKeyConfiguration | null) {
  if (!product) return undefined
  return product.card_license_type ?? inferCardLicenseType(product.title)
}

export default function CardManagementPage() {
  const [items, setItems] = useState<CardKeyConfiguration[]>([])
  const [keyword, setKeyword] = useState("")
  const [page, setPage] = useState(1)
  const [deleting, setDeleting] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<CardKeyConfiguration | null>(null)
  const [total, setTotal] = useState(0)
  const [revision, setRevision] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [formOpen, setFormOpen] = useState(false)
  const [editing, setEditing] = useState<CardKeyConfiguration | null>(null)
  const [type, setType] = useState<CardLicenseType>("M30")
  const [title, setTitle] = useState("")
  const [description, setDescription] = useState("")
  const [saving, setSaving] = useState(false)
  const [generating, setGenerating] = useState<CardKeyConfiguration | null>(null)
  const [specs, setSpecs] = useState<Pick<ProductSpec, "id" | "name">[]>([])
  const [generationType, setGenerationType] = useState<CardLicenseType>("M30")
  const [specId, setSpecId] = useState<string | null>(null)
  const [generationBusy, setGenerationBusy] = useState(false)
  const [loadingGenerator, setLoadingGenerator] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    const timer = window.setTimeout(() => {
      setLoading(true)
      setError("")
      cardKeyConfigurationApi.getList({ keyword: keyword.trim(), page, page_size: PAGE_SIZE }, controller.signal)
        .then(result => {
          if (!controller.signal.aborted) {
            setItems(result.list)
            setTotal(result.pagination.total)
            const lastPage = Math.max(1, Math.ceil(result.pagination.total / PAGE_SIZE))
            if (page > lastPage) setPage(lastPage)
          }
        })
        .catch(err => {
          if (!controller.signal.aborted) setError(err instanceof Error ? err.message : "卡密列表加载失败。")
        })
        .finally(() => { if (!controller.signal.aborted) setLoading(false) })
    }, 160)
    return () => { controller.abort(); window.clearTimeout(timer) }
  }, [keyword, page, revision])

  function openForm(product: CardKeyConfiguration | null) {
    setEditing(product)
    const selectedType = typeOf(product) ?? "M30"
    setType(selectedType)
    setTitle(product?.title ?? CARD_LICENSE_TYPES[selectedType].label)
    setDescription(product?.description ?? "")
    setFormOpen(true)
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving) return
    if (!title.trim()) {
      toast.error("请输入卡密名称")
      return
    }
    setSaving(true)
    const values = { title: title.trim(), description: description.trim(), card_license_type: type }
    try {
      if (editing) {
        await cardKeyConfigurationApi.update(editing.id, values)
      } else {
        await cardKeyConfigurationApi.create(values)
        setPage(1)
        setKeyword("")
      }
      setFormOpen(false)
      setRevision(value => value + 1)
      toast.success(editing ? "卡密配置已更新" : "卡密配置已添加")
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "保存失败。")
    } finally {
      setSaving(false)
    }
  }

  async function confirmDelete() {
    if (!deleteTarget || deleting) return
    setDeleting(true)
    try {
      await cardKeyConfigurationApi.deleteConfiguration(deleteTarget.id)
      setDeleteTarget(null)
      setRevision(value => value + 1)
      toast.success("已删除卡密配置")
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "删除失败")
    } finally {
      setDeleting(false)
    }
  }

  async function runAction(action: CardAction) {
    if (action.kind === "form") {
      openForm(action.product)
      return
    }

    setLoadingGenerator(true)
    try {
      const availableSpecs = await cardKeyConfigurationApi.specs(action.product.id)
      setGenerationType(typeOf(action.product) ?? "M30")
      setSpecs(availableSpecs)
      setSpecId(availableSpecs[0]?.id ?? null)
      setGenerating(action.product)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "卡密配置加载失败。")
    } finally {
      setLoadingGenerator(false)
    }
  }

  const pages = Math.max(1, Math.ceil(total / PAGE_SIZE))
  const knownType = typeOf(generating)
  const actionsDisabled = loadingGenerator

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold text-foreground">卡密管理</h1>
        <button type="button" className={primary} disabled={actionsDisabled} onClick={() => void runAction({ kind: "form", product: null })}>
          <Plus className="size-4" />添加卡密
        </button>
      </div>

      <input type="search" aria-label="搜索卡密名称" placeholder="搜索卡密名称…" value={keyword}
        onChange={event => { setKeyword(event.target.value); setPage(1) }} className={input + " max-w-sm"} />

      <div className="overflow-hidden rounded-xl border border-border bg-card">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-muted/50 text-muted-foreground">
              <tr>
                {["卡密名称", "卡密类型", "商品简介", "操作"].map(label => (
                  <th scope="col" key={label} className="whitespace-nowrap px-3 py-3 font-medium">{label}</th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {error || loading || items.length === 0 ? (
                <tr><td colSpan={4} className="px-3 py-8 text-center text-muted-foreground">
                  <span role={error ? "alert" : "status"}>{error || (loading ? "正在加载卡密配置…" : "暂无卡密配置")}</span>
                </td></tr>
              ) : items.map(product => {
                const licenseType = typeOf(product)
                return (
                  <tr key={product.id} className="h-12">
                    <td className="whitespace-nowrap px-3 py-3 font-medium">{product.title}</td>
                    <td className="whitespace-nowrap px-3 py-3 text-muted-foreground">{licenseType ? CARD_LICENSE_TYPES[licenseType].validity : "待配置"}</td>
                    <td className="max-w-48 truncate px-3 py-3 text-muted-foreground" title={product.description ?? ""}>{product.description || "—"}</td>
                    <td className="px-3 py-3">
                      <div className="flex gap-2 whitespace-nowrap">
                        <button type="button" className={rowAction} disabled={actionsDisabled} onClick={() => void runAction({ kind: "form", product })}><Pencil className="size-3.5" />编辑</button>
                        <button type="button" className={rowAction} disabled={actionsDisabled} onClick={() => void runAction({ kind: "generate", product })}><KeyRound className="size-3.5" />生成卡密</button>
                        <button type="button" className={rowAction + " text-destructive"} onClick={() => setDeleteTarget(product)}><Trash2 className="size-3.5" />删除</button>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-border px-4 py-3 text-sm text-muted-foreground">
          <span>共 {total} 条</span>
          <div className="flex items-center gap-2">
            <button type="button" className={secondary} disabled={loading || page === 1} onClick={() => setPage(page - 1)}>上一页</button>
            <span>{page} / {pages}</span>
            <button type="button" className={secondary} disabled={loading || page >= pages} onClick={() => setPage(page + 1)}>下一页</button>
          </div>
        </div>
      </div>

      <Modal open={!!deleteTarget} onClose={() => { if (!deleting) setDeleteTarget(null) }} className="max-w-md">
        <div className="space-y-4 p-6">
          <h2 className="text-lg font-semibold">删除卡密配置</h2>
          <p className="break-words text-sm text-muted-foreground">确认删除「{deleteTarget?.title}」？仅没有卡密记录的配置可以删除。</p>
          <div className="flex justify-end gap-2">
            <button type="button" className={secondary} disabled={deleting} onClick={() => setDeleteTarget(null)}>取消</button>
            <button type="button" className={secondary + " text-destructive"} disabled={deleting} onClick={() => void confirmDelete()}>确认删除</button>
          </div>
        </div>
      </Modal>

      <Modal open={formOpen} onClose={() => { if (!saving) setFormOpen(false) }} className="max-w-lg">
        <form onSubmit={save} className="space-y-4 p-6">
          <h2 className="text-xl font-semibold">{editing ? "编辑卡密" : "添加卡密"}</h2>
          <label className="block space-y-1.5 text-sm font-medium">
            <span>卡密类型</span>
            <select className={input} value={type} onChange={event => {
              const nextType = event.target.value as CardLicenseType
              setType(nextType)
              setTitle(CARD_LICENSE_TYPES[nextType].label)
            }}>
              {types.map(value => <option key={value} value={value}>{CARD_LICENSE_TYPES[value].label} · {CARD_LICENSE_TYPES[value].validity}</option>)}
            </select>
          </label>
          <label className="block space-y-1.5 text-sm font-medium">
            <span>卡密名称</span>
            <input required maxLength={255} className={input} value={title} onChange={event => setTitle(event.target.value)} />
          </label>
          <label className="block space-y-1.5 text-sm font-medium">
            <span>商品简介</span>
            <textarea className={input} rows={3} value={description} onChange={event => setDescription(event.target.value)} />
          </label>
          <div className="flex justify-end gap-2">
            <button type="button" className={secondary} disabled={saving} onClick={() => setFormOpen(false)}>取消</button>
            <button type="submit" className={primary} disabled={saving}>{saving ? "保存中…" : "保存"}</button>
          </div>
        </form>
      </Modal>

      <Modal open={!!generating} onClose={() => { if (!generationBusy) setGenerating(null) }} className="max-w-5xl">
        {generating && (
          <div className="space-y-4 p-6">
            <h2 className="text-lg font-semibold">生成卡密 · {generating.title}</h2>
            <p className="text-sm text-muted-foreground">新生成的卡密可直接在扶摇助手中激活。新生成的卡密会添加到列表顶部。</p>
            {!knownType && (
              <label className="block max-w-xs space-y-1.5 text-sm">
                <span>卡密类型</span>
                <select className={input} disabled={generationBusy} value={generationType} onChange={event => setGenerationType(event.target.value as CardLicenseType)}>
                  {types.map(value => <option key={value} value={value}>{CARD_LICENSE_TYPES[value].label}</option>)}
                </select>
              </label>
            )}
            {specs.length > 0 && (
              <label className="block max-w-xs space-y-1.5 text-sm">
                <span>库存规格</span>
                <select className={input} disabled={generationBusy} value={specId ?? ""} onChange={event => setSpecId(event.target.value)}>
                  {specs.map(spec => <option key={spec.id} value={spec.id}>{spec.name}</option>)}
                </select>
              </label>
            )}
            <CardLicenseGenerator key={`${generating.id}:${specId ?? ""}`} productId={generating.id} specId={specId} cardType={generationType}
              onGenerated={() => {
                setGenerating(current => current ? { ...current, card_license_type: generationType } : current)
                setRevision(value => value + 1)
              }} onBusyChange={setGenerationBusy} />
            <div className="flex justify-end gap-2">
              <button type="button" className={secondary} disabled={generationBusy} onClick={() => setGenerating(null)}>关闭</button>
              <button type="submit" form={CARD_LICENSE_GENERATION_FORM} disabled={generationBusy} className={primary}>{generationBusy ? "正在生成…" : "生成"}</button>
            </div>
          </div>
        )}
      </Modal>
    </div>
  )
}
