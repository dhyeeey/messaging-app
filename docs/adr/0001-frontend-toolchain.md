# ADR 0001 — Frontend toolchain

- Status: accepted (Phase 6)
- Related: D50, `docs/architecture/10-frontend.md`

## Context
The web client in `frontend/` targets Next.js 16, React 19 and TypeScript 7. TypeScript 7 is the native (Go) compiler and ships no JavaScript compiler API. `next build` normally type-checks through that API, so with TS 7 installed the build's type-check step cannot run.

## Decision
- Pin exact versions in `frontend/package.json`: `next` 16.4.0, `react` / `react-dom` 19.3.0, `typescript` 7.0.2, `tailwindcss` / `@tailwindcss/postcss` 4.3.3, `@tanstack/react-query` 5.104.2, `zustand` 5.0.15, `zod` 4.6.7, `lucide-react` 1.55.0.
- Set `experimental.useTypeScriptCli: true` in `next.config.ts`. Next then type-checks by running the project's `tsc` CLI, which works with TS 7.
- `pnpm typecheck` (`tsc --noEmit`) is the standalone check.
- Node.js 24 LTS runs `next dev`, `next build` and `next start`; pnpm 12.11.2 (pinned with `packageManager`) installs packages (D53, replacing Bun from D10). `frontend/pnpm-workspace.yaml` lists which dependencies may run install scripts (`allowBuilds`); `sharp` is denied because its prebuilt binaries need no script and `next/image` is unused.
- Tailwind 4 through PostCSS (`postcss.config.mjs`); theme colors are CSS variables mapped with `@theme inline` in `src/app/globals.css`, and dark mode is a class variant (`@custom-variant dark`), so there is no `tailwind.config` file.

## Alternatives considered
- **Stay on TypeScript 6 for the build and run TS 7 separately** (the fallback in doc 10). It works, but means two compilers that can disagree. Keep it as the fallback if `useTypeScriptCli` misbehaves: set `typescript` to the latest 6.x and remove the flag.
- **Skip type checking in `next build`** (`typescript.ignoreBuildErrors`). Rejected: type errors would reach production unnoticed.

## Consequences
- `useTypeScriptCli` is experimental; re-check it when upgrading Next.
- Editors need TS 7 language support (the TypeScript native preview extension, or the editor's bundled version once it is 7.x).
