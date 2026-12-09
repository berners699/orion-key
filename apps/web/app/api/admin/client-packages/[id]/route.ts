import { forwardClientPackageUpload } from "@/services/client-package-upload-proxy"

export async function POST(request: Request, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params
  if (!/^\d+$/.test(id)) {
    return Response.json({ code: 10001, message: "安装包编号无效" }, { status: 400 })
  }
  return forwardClientPackageUpload(request, `/api/admin/client-packages/${id}`)
}
