import type { NextConfig } from "next";
import path from "node:path";
import { fileURLToPath } from "node:url";

// Same-origin API access: the browser only calls this origin; Next proxies to the services.
// In Kubernetes the ingress does the same path routing.
const authUrl = process.env.AUTH_URL?.trim().replace(/\/$/, "");
const chatApiUrl = process.env.CHAT_API_URL?.trim().replace(/\/$/, "");
const appDir = path.dirname(fileURLToPath(import.meta.url));

const nextConfig: NextConfig = {
  reactStrictMode: true,
  // standalone is a `next build` output mode; leaving it on in `next dev` makes Turbopack rewrite
  // .next/standalone on every compile, which storms HMR on Windows.
  ...(process.env.NODE_ENV === "production" ? { output: "standalone" as const } : {}),
  // Pin the workspace root to this app. A stray lockfile under Desktop/home makes Turbopack watch
  // the parent tree (OneDrive, other projects), which storms HMR and never finishes /auth/refresh.
  outputFileTracingRoot: appDir,
  turbopack: {
    root: appDir,
  },
  experimental: {
    // TypeScript 7 has no JavaScript compiler API; next build runs the project-local tsc instead.
    useTypeScriptCli: true,
  },
  async rewrites() {
    if (!authUrl && !chatApiUrl) return [];
    if (!authUrl || !chatApiUrl) {
      throw new Error("Set both AUTH_URL and CHAT_API_URL in .env.local or leave both unset for ingress.");
    }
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
