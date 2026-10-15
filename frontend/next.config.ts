import type { NextConfig } from "next";

// Same-origin API access (D50): the browser only calls this origin; Next proxies to the services.
// In Kubernetes the ingress does the same path routing.
const authUrl = process.env.AUTH_URL ?? "http://localhost:8081";
const chatApiUrl = process.env.CHAT_API_URL ?? "http://localhost:8082";

const nextConfig: NextConfig = {
  reactStrictMode: true,
  experimental: {
    // TypeScript 7 has no JavaScript compiler API; next build runs the project-local tsc instead.
    useTypeScriptCli: true,
  },
  async rewrites() {
    return [
      { source: "/auth/:path*", destination: `${authUrl}/auth/:path*` },
      { source: "/users/:path*", destination: `${authUrl}/users/:path*` },
      { source: "/conversations", destination: `${chatApiUrl}/conversations` },
      { source: "/conversations/:path*", destination: `${chatApiUrl}/conversations/:path*` },
      { source: "/sync", destination: `${chatApiUrl}/sync` },
    ];
  },
};

export default nextConfig;
