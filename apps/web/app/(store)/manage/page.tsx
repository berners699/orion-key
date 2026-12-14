"use client"

import { useCallback, useEffect, useMemo, useState } from "react"
import { Copy, Download, Upload } from "lucide-react"
import { toast } from "sonner"
import { PlatformIcon } from "@/components/download/platform-icon"
import { Modal } from "@/components/ui/modal"
import { AdminAccess } from "@/components/admin/admin-access"
import { useAuth } from "@/lib/context"
import { copyText } from "@/lib/clipboard"
import { CLIENT_PLATFORMS, formatFileSize, getPackageFilePlatforms, PACKAGE_FILE_ACCEPT, PLATFORM_META, STATUS_META } from "@/lib/client-packages"
import { clientPackageApi, getApiErrorMessage } from "@/services/api"
import type { ClientPackageAdmin, ClientPackageStatus, ClientPlatformName } from "@/types"

const EMPTY_FORM = {
  name: "扶摇挂机助手",
  platform: "WINDOWS" as ClientPlatformName,
  version_name: "",
  version_code: "",
  changelog: "",
  status: "PUBLISHED" as ClientPackageStatus,
  force_update: false,
  min_os: "",
  internal_note: "",
}

type ScriptRow = ClientPackageAdmin & { publicPreview?: true }

export default function ManagePackagesPage() {
  const { user } = useAuth()
  const isAdmin = user?.role === "ADMIN"
  const [accessOpen, setAccessOpen] = useState(false)
  const [platform, setPlatform] = useState("")
  const [query, setQuery] = useState("")
  const [keyword, setKeyword] = useState("")
  const [page, setPage] = useState(1)
  const [pageSize, setPageSize] = useState(10)
  const [rows, setRows] = useState<ScriptRow[]>([])
  const [total, setTotal] = useState(0)
  const [counts, setCounts] = useState<Record<string, number>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [editing, setEditing] = useState<ScriptRow | null | undefined>(undefined)
  const [tab, setTab] = useState<"basic" | "advanced">("basic")
  const [form, setForm] = useState(EMPTY_FORM)
  const [file, setFile] = useState<File | null>(null)
  const [saving, setSaving] = useState(false)
  const [downloadingId, setDownloadingId] = useState<number | null>(null)
  const packageFilename = file?.name ?? editing?.original_filename
  const packagePlatforms = packageFilename ? getPackageFilePlatforms(packageFilename) : []
  const packagePlatformError = packageFilename && !packagePlatforms.includes(form.platform)
    ? `文件格式与 ${PLATFORM_META[form.platform].short} 不匹配，请更改平台或重新选择安装包`
    : ""

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setKeyword(query.trim())
      setPage(1)
    }, 300)
    return () => window.clearTimeout(timer)
  }, [query])

  const load = useCallback(async (signal?: AbortSignal) => {
    setLoading(true)
    setError("")
    try {
      if (!isAdmin) {
        const data = await clientPackageApi.latest()
        if (signal?.aborted) return
        const published = data.platforms.flatMap((item): ScriptRow[] => {
          if (!item.available || item.id === null || item.version_code === null || item.file_size === null
              || !item.name || !item.version_name || !item.original_filename || !item.download_path) return []
          return [{
            ...item, id: item.id, version_code: item.version_code, file_size: item.file_size,
            name: item.name, version_name: item.version_name, original_filename: item.original_filename,
            download_path: item.download_path, status: "PUBLISHED", internal_note: null, publicPreview: true,
          }]
        })
        const available = published.filter(item =>
          [item.name, item.version_name, item.version_code].some(value => String(value).toLowerCase().includes(keyword.toLowerCase())))
        const filtered = available.filter(item => !platform || item.platform === platform)
        setRows(filtered.slice((page - 1) * pageSize, page * pageSize))
        setTotal(filtered.length)
        setCounts({ all: available.length, ...Object.fromEntries(available.map(item => [item.platform.toLowerCase(), 1])) })
        return
      }
      const data = await clientPackageApi.adminList({ platform: platform || undefined, q: keyword || undefined, page, pageSize }, signal)
      if (signal?.aborted) return
      setRows(data.list)
      setTotal(data.pagination.total)
      setCounts(data.counts)
    } catch (err) {
      if (!signal?.aborted) setError(getApiErrorMessage(err, (key: string) => key))
    } finally {
      if (!signal?.aborted) setLoading(false)
    }
  }, [isAdmin, platform, keyword, page, pageSize])

  useEffect(() => {
    const controller = new AbortController()
    void load(controller.signal)
    return () => controller.abort()
  }, [load])

  const pages = Math.max(1, Math.ceil(total / pageSize))
  const filters = useMemo(() => [
    { id: "", label: "全部", count: counts.all ?? 0 },
    ...CLIENT_PLATFORMS.map(item => ({ id: item, label: PLATFORM_META[item].short, count: counts[item.toLowerCase()] ?? 0 })),
  ], [counts])

  const openCreate = () => {
    setEditing(null)
    setForm(EMPTY_FORM)
    setFile(null)
    setTab("basic")
  }

  const openEdit = (item: ScriptRow) => {
    setEditing(item)
    setForm({
      name: item.name,
      platform: item.platform,
      version_name: item.version_name,
      version_code: String(item.version_code),
      changelog: item.changelog ?? "",
      status: item.status,
      force_update: item.force_update,
      min_os: item.min_os ?? "",
      internal_note: item.internal_note ?? "",
    })
    setFile(null)
    setTab("basic")
  }

  const closeForm = () => {
    if (!saving) setEditing(undefined)
  }

  const selectPackageFile = (selected: File) => {
    const supportedPlatforms = getPackageFilePlatforms(selected.name)
    if (supportedPlatforms.length === 0) {
      toast.error("不支持此文件格式，请选择 .exe、.apk、.dmg、.ipa、.mobileconfig 或 .zip")
      return
    }
    if (supportedPlatforms.length === 1) {
      setForm(current => ({ ...current, platform: supportedPlatforms[0] }))
    }
    setFile(selected)
  }

  const save = async () => {
    if (saving) return
    if (!form.name.trim() || !form.version_name.trim() || !form.version_code.trim()) {
      toast.error("请填写名称、版本号和版本 Code")
      return
    }
    if (!editing && !file) {
      toast.error("请上传安装包文件")
      return
    }
    if (packagePlatformError) {
      toast.error(packagePlatformError)
      return
    }
    if (file && file.size > 200 * 1024 * 1024) {
      toast.error("安装包不能超过 200 MB")
      return
    }
    if (!isAdmin) {
      setAccessOpen(true)
      return
    }
    const body = new FormData()
    body.set("name", form.name.trim())
    body.set("platform", form.platform)
    body.set("version_name", form.version_name.trim())
    body.set("version_code", form.version_code.trim())
    body.set("changelog", form.changelog)
    body.set("status", form.status)
    body.set("force_update", String(form.force_update))
    body.set("min_os", form.min_os)
    if (!editing?.publicPreview) body.set("internal_note", form.internal_note)
    if (file) body.set("file", file)
    setSaving(true)
    try {
      await clientPackageApi.save(editing?.id ?? null, body)
      toast.success(editing ? "已保存" : "已上传")
      setEditing(undefined)
      await load()
    } catch (err) {
      toast.error(getApiErrorMessage(err, (key: string) => key))
    } finally {
      setSaving(false)
    }
  }

  const copyLink = async (item: ClientPackageAdmin) => {
    try {
      await copyText(new URL(`/download/${item.id}`, window.location.origin).href)
      toast.success("已复制下载链接")
    } catch {
      toast.error("复制失败，请检查浏览器剪贴板权限")
    }
  }

  const downloadTestPackage = async (item: ClientPackageAdmin) => {
    setDownloadingId(item.id)
    try {
      const fileUrl = URL.createObjectURL(await clientPackageApi.adminFile(item.id))
      const link = document.createElement("a")
      link.href = fileUrl
      link.download = item.original_filename
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(fileUrl), 1000)
    } catch (err) {
      toast.error(getApiErrorMessage(err, (key: string) => key))
    } finally {
      setDownloadingId(null)
    }
  }

  return (
    <div>
      <Modal open={accessOpen} onClose={() => setAccessOpen(false)} className="max-w-md">
        <AdminAccess onSuccess={() => setAccessOpen(false)} />
      </Modal>
      <div className="mb-5 flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold text-foreground">脚本管理（安装包）</h1>
          <p className="mt-1 text-sm text-muted-foreground">管理 Windows、Android、macOS、iOS 等平台的扶摇挂机助手安装包</p>
        </div>
        <input
          value={query}
          onChange={event => setQuery(event.target.value)}
          placeholder="搜索名称、版本、Code"
          className="h-10 w-full rounded-lg border border-input bg-background px-3 text-sm sm:w-64"
        />
      </div>

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2">
          {filters.map(item => (
            <button
              key={item.id || "all"}
              type="button"
              onClick={() => { setPlatform(item.id); setPage(1) }}
              className={`rounded-full px-3 py-1.5 text-sm ${platform === item.id ? "bg-emerald-500 text-white" : "bg-muted text-foreground"}`}
            >
              {item.label} <span className="opacity-80">{item.count}</span>
            </button>
          ))}
        </div>
        <button type="button" onClick={openCreate} className="inline-flex items-center gap-1 rounded-lg bg-emerald-500 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-600">
          <Upload className="h-4 w-4" /> 上传新版本
        </button>
      </div>

      <div className="overflow-hidden rounded-xl border border-border bg-card">
        <div className="overflow-x-auto">
          <table className="min-w-[860px] w-full text-left text-sm">
            <thead className="bg-muted/50 text-muted-foreground">
              <tr>
                {["ID", "脚本名称", "平台", "版本", "文件大小", "更新说明", "状态", "更新时间", "操作"].map(heading => (
                  <th key={heading} className="px-3 py-3 font-medium">{heading}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {loading && <tr><td colSpan={9} className="px-3 py-8 text-center text-muted-foreground">正在加载…</td></tr>}
              {!loading && error && <tr><td colSpan={9} className="px-3 py-8 text-center text-red-600">{error}</td></tr>}
              {!loading && !error && rows.length === 0 && <tr><td colSpan={9} className="px-3 py-8 text-center text-muted-foreground">还没有安装包</td></tr>}
              {!loading && !error && rows.map(item => (
                <tr key={item.id} className="h-12 border-t border-border">
                  <td className="px-3 py-3">{item.id}</td>
                  <td className="max-w-48 truncate px-3 py-3" title={item.name}>{item.name}</td>
                  <td className="px-3 py-3"><span className="inline-flex items-center gap-2"><PlatformIcon platform={item.platform} className="h-4 w-4" />{PLATFORM_META[item.platform].short}</span></td>
                  <td className="px-3 py-3">v{item.version_name}</td>
                  <td className="px-3 py-3">{formatFileSize(item.file_size)}</td>
                  <td className="max-w-48 truncate px-3 py-3" title={item.changelog ?? ""}>{item.changelog || "—"}</td>
                  <td className="px-3 py-3">
                    <span className={`rounded-full px-2 py-1 text-xs ${STATUS_META[item.status].className}`}>{STATUS_META[item.status].label}</span>
                  </td>
                  <td className="px-3 py-3 whitespace-nowrap">{item.updated_at}</td>
                  <td className="px-3 py-3">
                    <div className="flex gap-2">
                      <button type="button" className="text-emerald-600" onClick={() => openEdit(item)}>编辑</button>
                      {item.status === "PUBLISHED" && (
                        <button type="button" className="inline-flex items-center gap-1 whitespace-nowrap text-muted-foreground" onClick={() => void copyLink(item)}><Copy className="size-3.5" />复制链接</button>
                      )}
                      {item.status === "TESTING" && (
                        <button type="button" className="inline-flex items-center gap-1 whitespace-nowrap text-muted-foreground disabled:opacity-60" disabled={downloadingId !== null} onClick={() => void downloadTestPackage(item)}><Download className="size-3.5" />{downloadingId === item.id ? "下载中…" : "内部下载"}</button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-3 border-t border-border px-3 py-3 text-sm text-muted-foreground">
          <span>共 {total} 条</span>
          <div className="flex items-center gap-2">
            <button type="button" disabled={page <= 1} className="rounded border px-2 py-1 disabled:opacity-40" onClick={() => setPage(value => value - 1)}>上一页</button>
            <span>{page} / {pages}</span>
            <button type="button" disabled={page >= pages} className="rounded border px-2 py-1 disabled:opacity-40" onClick={() => setPage(value => value + 1)}>下一页</button>
            <select value={pageSize} className="rounded border bg-background px-2 py-1" onChange={event => { setPageSize(Number(event.target.value)); setPage(1) }}>
              {[10, 20, 50].map(size => <option key={size} value={size}>{size} 条/页</option>)}
            </select>
          </div>
        </div>
      </div>

      <Modal open={editing !== undefined && !accessOpen} onClose={closeForm} className="max-w-2xl bg-white p-0 text-slate-900">
        <div className="flex items-center justify-between border-b px-5 py-4">
          <h2 className="text-lg font-semibold">{editing ? "编辑脚本" : "上传脚本"}</h2>
          <button type="button" className="text-slate-400" onClick={closeForm} aria-label="关闭">×</button>
        </div>
        <div className="flex gap-6 border-b px-5 text-sm">
          <button type="button" className={`py-3 ${tab === "basic" ? "border-b-2 border-emerald-500 font-medium text-emerald-600" : "text-slate-500"}`} onClick={() => setTab("basic")}>基本信息</button>
          <button type="button" className={`py-3 ${tab === "advanced" ? "border-b-2 border-emerald-500 font-medium text-emerald-600" : "text-slate-500"}`} onClick={() => setTab("advanced")}>高级设置</button>
        </div>
        {tab === "basic" ? (
          <div className="grid gap-4 p-5 sm:grid-cols-2">
            <label className="text-sm">脚本名称 *
              <input className="mt-1 w-full rounded-lg border px-3 py-2" value={form.name} onChange={event => setForm({ ...form, name: event.target.value })} />
            </label>
            <label className="text-sm">平台 *
              <select className="mt-1 w-full rounded-lg border px-3 py-2" value={form.platform} onChange={event => {
                setForm({ ...form, platform: event.target.value as ClientPlatformName })
              }}>
                {CLIENT_PLATFORMS.map(item => <option key={item} value={item}>{PLATFORM_META[item].short}</option>)}
              </select>
            </label>
            <div className="sm:col-span-2">
              <div id="package-file-label" className="mb-1 text-sm">安装包文件 *</div>
              <label className="flex items-center justify-between rounded-xl border border-emerald-100 bg-emerald-50/60 px-3 py-3 text-sm">
                <span className="flex items-center gap-2">
                  <Download className="h-4 w-4 text-emerald-600" />
                  <span>
                    <span className="block">{packageFilename || "选择安装包"}</span>
                    {packageFilename && <span className="text-xs text-slate-500">{formatFileSize(file?.size ?? editing?.file_size)}</span>}
                  </span>
                </span>
                <span className="shrink-0 rounded-md border bg-white px-2 py-1 text-xs">{packageFilename ? "重新选择" : "选择文件"}</span>
                <input
                  aria-labelledby="package-file-label"
                  aria-describedby={packagePlatformError ? "package-file-help package-file-error" : "package-file-help"}
                  aria-invalid={Boolean(packagePlatformError)}
                  type="file"
                  accept={PACKAGE_FILE_ACCEPT}
                  className="sr-only"
                  onChange={event => {
                    const selected = event.currentTarget.files?.[0]
                    event.currentTarget.value = ""
                    if (selected) selectPackageFile(selected)
                  }}
                />
              </label>
              <p id="package-file-help" className="mt-1.5 text-xs text-slate-500">
                {CLIENT_PLATFORMS.map(item => `${PLATFORM_META[item].short}：${PLATFORM_META[item].extensions.join(" / ")}`).join("；")}。ZIP 请手动确认平台。
              </p>
              {packagePlatformError && <p id="package-file-error" role="alert" className="mt-1 text-xs text-red-600">{packagePlatformError}</p>}
            </div>
            <label className="text-sm">版本号 *
              <input className="mt-1 w-full rounded-lg border px-3 py-2" placeholder="1.2.0" value={form.version_name} onChange={event => setForm({ ...form, version_name: event.target.value })} />
            </label>
            <label className="text-sm">版本 Code *
              <input className="mt-1 w-full rounded-lg border px-3 py-2" placeholder="120" inputMode="numeric" value={form.version_code} onChange={event => setForm({ ...form, version_code: event.target.value.replace(/\D/g, "") })} />
            </label>
            <label className="text-sm sm:col-span-2">更新说明
              <textarea className="mt-1 min-h-24 w-full rounded-lg border px-3 py-2" value={form.changelog} onChange={event => setForm({ ...form, changelog: event.target.value })} />
            </label>
            <fieldset className="sm:col-span-2">
              <legend className="mb-2 text-sm">状态</legend>
              <div className="flex flex-wrap gap-4 text-sm">
                {(Object.keys(STATUS_META) as ClientPackageStatus[]).map(status => (
                  <label key={status} className="inline-flex items-center gap-2">
                    <input type="radio" name="status" checked={form.status === status} onChange={() => setForm({ ...form, status })} />
                    {STATUS_META[status].label}（{STATUS_META[status].hint}）
                  </label>
                ))}
              </div>
            </fieldset>
          </div>
        ) : (
          <div className="space-y-4 p-5">
            <label className="block text-sm">最低系统说明
              <input className="mt-1 w-full rounded-lg border px-3 py-2" placeholder="留空则使用下载页的默认系统说明" value={form.min_os} onChange={event => setForm({ ...form, min_os: event.target.value })} />
            </label>
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={form.force_update} onChange={event => setForm({ ...form, force_update: event.target.checked })} />
              标记为强制更新
            </label>
            {!editing?.publicPreview && (
              <label className="block text-sm">内部备注
                <textarea className="mt-1 min-h-24 w-full rounded-lg border px-3 py-2" value={form.internal_note} onChange={event => setForm({ ...form, internal_note: event.target.value })} />
              </label>
            )}
            <p className="text-xs text-slate-500">只有「已发布」的安装包可以被用户下载。</p>
          </div>
        )}
        <div className="flex justify-end gap-3 border-t px-5 py-4">
          <button type="button" className="rounded-lg border px-4 py-2 text-sm" onClick={closeForm}>取消</button>
          <button type="button" disabled={saving} className="rounded-lg bg-emerald-500 px-4 py-2 text-sm font-medium text-white disabled:opacity-60" onClick={() => void save()}>{saving ? "保存中…" : "保存"}</button>
        </div>
      </Modal>
    </div>
  )
}
