import { forwardClientPackageUpload } from "@/services/client-package-upload-proxy"

export function POST(request: Request) {
  return forwardClientPackageUpload(request, "/api/admin/add-packegs")
}
