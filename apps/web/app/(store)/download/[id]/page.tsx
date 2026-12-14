import Link from "next/link"
import { ArrowLeft, Download } from "lucide-react"
import { PlatformIcon } from "@/components/download/platform-icon"
import { formatFileSize, PLATFORM_META } from "@/lib/client-packages"
import { getPublishedClientPackage } from "@/services/api-server"

export const metadata = { title: "安装包下载" }

export default async function PackageDownloadPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params
  const item = /^[1-9][0-9]{0,18}$/.test(id) && BigInt(id) <= BigInt("9223372036854775807")
    ? await getPublishedClientPackage(id)
    : null

  return (
    <section className="mx-auto max-w-lg space-y-5 py-4 sm:py-10">
      <Link href="/download" className="inline-flex items-center gap-2 text-sm text-muted-foreground hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden="true" />全部下载
      </Link>
      {item?.download_path ? (
        <article className="overflow-hidden rounded-2xl border border-border bg-card shadow-sm">
          <div className="bg-emerald-50 px-6 py-7 dark:bg-emerald-950/50 sm:px-8">
            <div className="mb-4 flex size-12 items-center justify-center rounded-xl bg-card">
              <PlatformIcon platform={item.platform} className="size-7" />
            </div>
            <h1 className="break-words text-2xl font-bold text-foreground">{item.name}</h1>
            <p className="mt-2 text-sm text-muted-foreground">{PLATFORM_META[item.platform].short} · v{item.version_name}</p>
          </div>
          <div className="space-y-6 px-6 py-6 sm:px-8">
            <dl className="grid gap-3 text-sm">
              <div><dt className="text-muted-foreground">文件名</dt><dd className="mt-1 [overflow-wrap:anywhere]">{item.original_filename}</dd></div>
              <div><dt className="text-muted-foreground">文件大小</dt><dd className="mt-1">{formatFileSize(item.file_size)}</dd></div>
            </dl>
            {item.changelog?.trim() && (
              <div className="border-t border-border pt-4 text-sm">
                <h2 className="font-medium">更新说明</h2>
                <p className="mt-2 whitespace-pre-wrap [overflow-wrap:anywhere] text-muted-foreground">{item.changelog}</p>
              </div>
            )}
            <a href={item.download_path} className="inline-flex w-full items-center justify-center gap-2 rounded-lg bg-emerald-700 px-4 py-3 text-sm font-medium text-white hover:bg-emerald-800">
              <Download className="size-4" aria-hidden="true" />下载文件
            </a>
          </div>
        </article>
      ) : (
        <div className="rounded-2xl border border-border bg-card p-6">
          <h1 className="text-xl font-semibold">安装包暂不可下载</h1>
          <p className="mt-2 text-sm text-muted-foreground">该链接对应的版本可能已下线。你可以前往全部下载查看已发布版本。</p>
        </div>
      )}
    </section>
  )
}
