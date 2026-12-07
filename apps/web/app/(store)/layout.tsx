import type { ReactNode } from "react"
import { SiteTabs } from "@/components/layout/site-tabs"

export default function StoreLayout({ children }: { children: ReactNode }) {
  return (
    <main className="mx-auto max-w-7xl px-4 pb-12 pt-5 sm:px-6 lg:px-8">
      <SiteTabs />
      {children}
    </main>
  )
}
