const MAX_REQUEST_BYTES = 201 * 1024 * 1024

export async function forwardClientPackageUpload(request: Request, endpoint: string) {
  const contentLength = request.headers.get("content-length")
  if (contentLength && Number(contentLength) > MAX_REQUEST_BYTES) {
    return Response.json({ code: 10001, message: "上传内容超出大小限制，单个文件不能超过 200MB" }, { status: 413 })
  }

  const headers = new Headers()
  for (const name of ["authorization", "content-type", "content-length", "origin"]) {
    const value = request.headers.get(name)
    if (value) headers.set(name, value)
  }

  const backend = process.env.BACKEND_URL || "http://localhost:8083"
  // Forward the multipart stream directly. Next rewrites clone and truncate request bodies.
  const options: RequestInit & { duplex: "half" } = {
    method: "POST",
    body: request.body,
    duplex: "half",
    headers,
    redirect: "manual",
    signal: request.signal,
  }
  try {
    const upstream = await fetch(new URL(endpoint, backend), options)
    return new Response(upstream.body, {
      status: upstream.status,
      headers: {
        "Content-Type": upstream.headers.get("content-type") ?? "application/json",
        "Cache-Control": "no-store",
      },
    })
  } catch {
    return Response.json({ code: 10006, message: "安装包上传连接中断，请重试" }, { status: 502 })
  }
}
