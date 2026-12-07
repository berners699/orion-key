import type { MetadataRoute } from "next"

export default function robots(): MetadataRoute.Robots {
  const baseUrl = process.env.NEXT_PUBLIC_BASE_URL || "http://localhost:3000"
  return {
    rules: [
      {
        userAgent: "*",
        allow: "/",
        disallow: ["/admin/", "/manage", "/card-keys", "/checkout", "/cart", "/pay/", "/order-query"],
      },
    ],
    sitemap: `${baseUrl}/sitemap.xml`,
  }
}
