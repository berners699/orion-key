import type { ClientPlatformName } from "@/types"

export function PlatformIcon({ platform, className = "h-8 w-8" }: { platform: ClientPlatformName; className?: string }) {
  if (platform === "WINDOWS") {
    return (
      <svg viewBox="0 0 24 24" className={className} aria-hidden="true">
        <path fill="#00adef" d="M3 5.2 10.6 4.2v7.2H3zm8.4-1.2L21 2.7v8.7h-9.6zM3 12.6h7.6V20L3 18.8zm8.4.1H21V21l-9.6-1.3z" />
      </svg>
    )
  }
  if (platform === "ANDROID") {
    return (
      <svg viewBox="0 0 24 24" className={className} aria-hidden="true">
        <path fill="#3ddc84" d="M7 8.5h10a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2h-1v1.2a1 1 0 1 1-2 0V20H10v1.2a1 1 0 1 1-2 0V20H7a2 2 0 0 1-2-2v-7.5a2 2 0 0 1 2-2zm1.2-2.2.8-1.4a.4.4 0 0 1 .7.4L9 6.1a6 6 0 0 1 6 0l-.7-1.2a.4.4 0 1 1 .7-.4l.8 1.4A5.5 5.5 0 0 0 8.2 6.3zM9 11.2a.8.8 0 1 0 0-1.6.8.8 0 0 0 0 1.6zm6 0a.8.8 0 1 0 0-1.6.8.8 0 0 0 0 1.6z" />
      </svg>
    )
  }
  return (
    <svg viewBox="0 0 24 24" className={className} aria-hidden="true">
      <path fill={platform === "IOS" ? "#111827" : "#111827"} d="M16.4 12.7c0-2.2 1.8-3.2 1.9-3.3-1-1.5-2.6-1.7-3.2-1.7-1.3-.1-2.6.8-3.3.8s-1.7-.8-2.9-.7c-1.5.1-2.8.9-3.6 2.2-1.5 2.7-.4 6.6 1.1 8.8.7 1.1 1.6 2.3 2.7 2.2 1.1 0 1.5-.7 2.8-.7s1.7.7 2.9.7 1.9-1.1 2.6-2.2c.8-1.2 1.2-2.4 1.2-2.4s-2.2-.9-2.2-3.5zM14.7 6.8c.6-.8 1-1.8.9-2.8-1 .1-2.1.6-2.8 1.4-.6.7-1.1 1.8-.9 2.8 1 .1 2.1-.5 2.8-1.4z" />
    </svg>
  )
}
