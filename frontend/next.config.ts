import type { NextConfig } from "next";

// Frontend gọi /api/... cùng origin; Next.js chuyển tiếp sang backend Spring Boot.
// Nhờ vậy cookie đăng nhập là cookie của localhost:3000, không cần CORS.
const backend = process.env.BACKEND_URL ?? "http://localhost:8081";

const nextConfig: NextConfig = {
  agentRules: false,
  experimental: { agentUpgrade: false },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backend}/api/:path*` }];
  },
};

export default nextConfig;
