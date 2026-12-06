"use client"

import { useEffect, useState } from "react"
import { Check, Download } from "lucide-react"
import { clientPackageApi } from "@/services/api"
import type { ClientPackagePublic } from "@/types"
import { CLIENT_PLATFORMS, detectPlatform, formatFileSize, PLATFORM_META } from "@/lib/client-packages"
import { PlatformArt } from "./platform-art"
import { PlatformIcon } from "./platform-icon"

export function DownloadHome() {
  const [items, setItems] = useState<ClientPackagePublic[] | null>(null)
  const [productName, setProductName] = useState("扶摇挂机助手")
  const [error, setError] = useState(false)

  useEffect(() => {
    let active = true
    clientPackageApi.latest()
      .then(data => {
        if (active) {
          setItems(data.platforms)
          setProductName(data.product_name)
        }
      })
      .catch(() => {
        if (active) setError(true)
      })
    return () => { active = false }
  }, [])

  const byPlatform = new Map((items ?? []).map(item => [item.platform, item]))
  const loading = !items && !error
  const preferred = detectPlatform()
  const preferredPackage = preferred ? byPlatform.get(preferred) : undefined
  const preferredDownload = preferredPackage?.available ? preferredPackage.download_path : undefined

  return (
    <>
      <section className="grid items-center gap-8 rounded-2xl bg-gradient-to-br from-emerald-50 to-teal-50 px-5 py-8 text-center dark:from-emerald-950/60 dark:to-teal-950/40 md:grid-cols-2 md:px-10 md:py-11 md:text-left">
        <div>
          <h1 className="text-3xl font-bold tracking-tight text-foreground md:text-4xl">{productName}</h1>
          <p className="mt-2 text-sm text-muted-foreground md:text-base">多平台客户端，稳定高效，安全可靠</p>
          <ul className="mt-5 hidden space-y-2 text-sm text-foreground md:block">
            <li className="flex items-center gap-2"><Check className="size-4 text-emerald-600" />Windows、Android、macOS 和 iOS</li>
            <li className="flex items-center gap-2"><Check className="size-4 text-emerald-600" />支持卡密授权登录</li>
          </ul>
          <a href={preferredDownload || "#download-versions"} download={preferredDownload ? "" : undefined} className="mt-6 hidden w-fit items-center gap-2 rounded-lg bg-emerald-700 px-5 py-2.5 text-sm font-medium text-white hover:bg-emerald-800 md:inline-flex">
            <Download className="size-4" />立即下载
          </a>
        </div>
        <PlatformArt />
      </section>

      <section id="download-versions" className="scroll-mt-24 pt-7">
        <h2 className="text-lg font-semibold md:text-center md:text-2xl">选择适合你的版本下载</h2>
        <p role="status" className="mb-2 min-h-6 text-sm text-muted-foreground md:text-center">
          {error ? "暂时无法加载安装包，请稍后刷新。" : loading ? "正在读取已发布的安装包…" : ""}
        </p>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4" aria-busy={loading}>
          {CLIENT_PLATFORMS.map(platform => (
            <PlatformCard key={platform} item={byPlatform.get(platform)} platform={platform} loading={loading} />
          ))}
        </div>
      </section>
    </>
  )
}

function PlatformCard({ item, platform, loading }: {
  item?: ClientPackagePublic
  platform: ClientPackagePublic["platform"]
  loading: boolean
}) {
  const meta = PLATFORM_META[platform]
  const downloadPath = item?.available ? item.download_path : undefined
  const extension = item?.original_filename?.split(".").at(-1)?.toUpperCase()

  return (
    <article className="flex min-h-20 items-center gap-3 rounded-xl border border-border bg-card p-3 shadow-sm lg:min-h-40 lg:flex-wrap lg:p-4">
      <div className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-emerald-50 dark:bg-emerald-900/30">
        <PlatformIcon platform={platform} className="size-6" />
      </div>
      <div className="min-w-0 flex-1">
        <h3 className="font-semibold">{meta.label}</h3>
        <p className="truncate text-xs text-muted-foreground lg:hidden">
          {downloadPath ? `v${item?.version_name} · ${formatFileSize(item?.file_size)}` : loading ? "—" : "暂无已发布版本"}
        </p>
        <p className="hidden truncate text-xs text-muted-foreground lg:block">{item?.min_os || meta.system}</p>
      </div>
      <p className="hidden w-full text-xs text-muted-foreground lg:block">
        {downloadPath ? `版本 v${item?.version_name} · ${formatFileSize(item?.file_size)}` : loading ? "—" : "暂无已发布版本"}
      </p>
      {downloadPath ? (
        <a href={downloadPath} download className="inline-flex shrink-0 items-center justify-center gap-1.5 rounded-lg bg-emerald-700 px-3 py-2 text-sm font-medium text-white hover:bg-emerald-800 lg:w-full">
          <Download className="size-4" />下载{extension && <span className="hidden lg:inline">{extension}</span>}
        </a>
      ) : (
        <button type="button" disabled className="shrink-0 rounded-lg bg-muted px-3 py-2 text-sm text-muted-foreground lg:w-full">
          {loading ? "加载中" : "暂无安装包"}
        </button>
      )}
    </article>
  )
}
