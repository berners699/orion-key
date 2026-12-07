"use client"

import { useState, type FormEvent } from "react"
import Link from "next/link"
import { useAuth, useLocale } from "@/lib/context"
import { Turnstile, useTurnstile } from "@/components/shared/turnstile"
import { authApi, getApiErrorMessage, setToken, setTurnstileHeaders } from "@/services/api"

const input = "mt-1.5 h-10 w-full rounded-lg border border-input bg-background px-3 focus:outline-none focus:ring-2 focus:ring-ring"

export function AdminAccess({ onSuccess }: { onSuccess?: () => void } = {}) {
  const { setUser } = useAuth()
  const { t } = useLocale()
  const [account, setAccount] = useState("")
  const [password, setPassword] = useState("")
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const { turnstileToken, setTurnstileToken, handleTurnstileReset } = useTurnstile()

  async function handleLogin(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy || !account.trim() || !password) return
    setError("")
    setBusy(true)
    try {
      setTurnstileHeaders(turnstileToken)
      const result = await authApi.login({ account: account.trim(), password })
      if (result.user.role !== "ADMIN") {
        setError("此账号没有后台管理权限。")
        handleTurnstileReset()
        return
      }
      setToken(result.token)
      setUser(result.user)
      onSuccess?.()
    } catch (err) {
      setError(getApiErrorMessage(err, t))
      handleTurnstileReset()
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className={onSuccess ? "p-4" : "mx-auto flex min-h-[60vh] max-w-md items-center px-4 py-8"}>
      <form onSubmit={handleLogin} className="w-full space-y-4 rounded-xl border border-border bg-card p-6 shadow-sm">
        <h1 className="text-xl font-semibold">管理后台</h1>
        <label htmlFor="account" className="block text-sm font-medium">
          {t("auth.usernameOrEmail")}
          <input id="account" autoComplete="username" required className={input} value={account} onChange={e => setAccount(e.target.value)} />
        </label>
        <label htmlFor="password" className="block text-sm font-medium">
          {t("auth.password")}
          <input id="password" type="password" autoComplete="current-password" required className={input} value={password} onChange={e => setPassword(e.target.value)} />
        </label>
        <Turnstile onSuccess={setTurnstileToken} onError={handleTurnstileReset} />
        {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
        <button type="submit" disabled={busy} className="w-full rounded-lg bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground disabled:opacity-60">
          {busy ? "正在验证…" : "进入后台"}
        </button>
        {!onSuccess && <Link href="/download" className="block text-center text-sm text-muted-foreground hover:text-foreground">返回软件下载</Link>}
      </form>
    </div>
  )
}
