"use client"

import Link from "next/link"
import { usePathname } from "next/navigation"
import { cn } from "@/lib/utils"

const tabs = [
  { href: "/download", label: "软件下载" },
  { href: "/manage", label: "脚本管理" },
  { href: "/card-keys", label: "卡密管理" },
]

export function SiteTabs() {
  const pathname = usePathname()

  return (
    <nav aria-label="站点导航" className="mb-5 flex flex-wrap items-center gap-2 text-sm font-medium">
      {tabs.map(({ href, label }) => {
        const active = pathname === href
        return (
          <Link
            key={href}
            href={href}
            aria-current={active ? "page" : undefined}
            className={cn(
              "rounded-lg px-4 py-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
              active ? "bg-muted text-foreground" : "text-muted-foreground hover:bg-muted hover:text-foreground",
            )}
          >
            {label}
          </Link>
        )
      })}
    </nav>
  )
}
