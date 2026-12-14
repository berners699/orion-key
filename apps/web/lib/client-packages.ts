import type { ClientPlatformName, ClientPackageStatus } from "@/types"

export const CLIENT_PLATFORMS: ClientPlatformName[] = ["WINDOWS", "ANDROID", "MACOS", "IOS"]

export const PLATFORM_META: Record<ClientPlatformName, {
  label: string
  short: string
  system: string
  action: string
  extensions: readonly string[]
}> = {
  WINDOWS: { label: "Windows 版", short: "Windows", system: "适用于 Windows 7/10/11", action: "下载 EXE", extensions: [".exe", ".zip"] },
  ANDROID: { label: "Android 版", short: "Android", system: "适用于 Android 8.0 及以上", action: "下载 APK", extensions: [".apk"] },
  MACOS: { label: "macOS 版", short: "macOS", system: "适用于 macOS 12 及以上", action: "下载 DMG", extensions: [".dmg", ".zip"] },
  IOS: { label: "iOS 版", short: "iOS", system: "适用于 iOS 14 及以上", action: "下载 IPA", extensions: [".ipa", ".mobileconfig"] },
}

export const PACKAGE_FILE_ACCEPT = [...new Set(CLIENT_PLATFORMS.flatMap(platform => PLATFORM_META[platform].extensions))].join(",")

export function getPackageFilePlatforms(filename: string): ClientPlatformName[] {
  const dot = filename.lastIndexOf(".")
  const extension = dot === -1 ? "" : filename.slice(dot).toLowerCase()
  return CLIENT_PLATFORMS.filter(platform => PLATFORM_META[platform].extensions.includes(extension))
}

export const STATUS_META: Record<ClientPackageStatus, { label: string; hint: string; className: string }> = {
  PUBLISHED: { label: "已发布", hint: "对外展示下载", className: "bg-emerald-50 text-emerald-600" },
  TESTING: { label: "测试中", hint: "仅内部可见", className: "bg-amber-50 text-amber-600" },
  OFFLINE: { label: "已下线", hint: "停止下载", className: "bg-slate-100 text-slate-500" },
}

export function formatFileSize(bytes: number | null | undefined) {
  if (bytes == null) return ""
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

export function detectPlatform(): ClientPlatformName | null {
  if (typeof navigator === "undefined") return null
  const ua = navigator.userAgent
  if (/Android/i.test(ua)) return "ANDROID"
  if (/iPhone|iPad|iPod/i.test(ua)) return "IOS"
  if (/Mac OS X/i.test(ua)) return "MACOS"
  if (/Windows/i.test(ua)) return "WINDOWS"
  return null
}
