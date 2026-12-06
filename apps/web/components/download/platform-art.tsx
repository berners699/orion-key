import type { ReactNode } from "react"
import { PlatformIcon } from "./platform-icon"

function Screen({ children, className }: { children: ReactNode; className: string }) {
  return (
    <div className={`absolute flex items-center justify-center rounded-2xl border-slate-800 bg-gradient-to-b from-white to-emerald-50 shadow-xl ${className}`}>
      {children}
    </div>
  )
}

export function PlatformArt() {
  return (
    <div className="relative mx-auto h-52 w-full max-w-lg md:h-72" aria-hidden="true">
      <Screen className="right-8 top-2 h-36 w-52 border-8 md:h-44 md:w-64">
        <PlatformIcon platform="WINDOWS" className="h-14 w-14" />
      </Screen>
      <Screen className="bottom-3 left-0 h-24 w-36 border-[6px] md:h-28 md:w-44">
        <PlatformIcon platform="MACOS" className="h-10 w-10" />
      </Screen>
      <Screen className="bottom-4 right-10 h-28 w-14 border-4 md:h-32">
        <PlatformIcon platform="ANDROID" className="h-8 w-8" />
      </Screen>
      <Screen className="bottom-1 right-0 h-24 w-12 border-4">
        <PlatformIcon platform="IOS" className="h-6 w-6" />
      </Screen>
    </div>
  )
}
