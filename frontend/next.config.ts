import type { NextConfig } from "next";

const rawOrigin = process.env.API_ORIGIN ?? "http://localhost:8080";
const cleanOrigin = rawOrigin.replace(/\/+$/, "").replace(/\/api\/?$/, "");

const nextConfig: NextConfig = {
  async rewrites() {
    return [
      {
        source: "/api/:path*",
        destination: `${cleanOrigin}/api/:path*`,
      },
    ];
  },
};

export default nextConfig;
