function copyWithSelection(value: string) {
  const area = document.createElement("textarea")
  area.value = value
  area.setAttribute("readonly", "")
  area.style.position = "fixed"
  area.style.top = "0"
  area.style.left = "0"
  area.style.opacity = "0"
  document.body.appendChild(area)
  area.focus()
  area.select()
  area.setSelectionRange(0, value.length)
  let copied = false
  try {
    copied = document.execCommand("copy")
  } finally {
    document.body.removeChild(area)
  }
  return copied
}

/** HTTP 页面没有安全上下文，clipboard API 会直接失败，这时改用选区复制。 */
export async function copyText(value: string) {
  if (window.isSecureContext && navigator.clipboard?.writeText) {
    await navigator.clipboard.writeText(value)
    return
  }
  if (!copyWithSelection(value)) {
    throw new Error("copy failed")
  }
}
