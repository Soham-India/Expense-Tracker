# Expense Tracker — Frontend

Next.js App Router frontend for the three-domain Expense Tracker (**Ideal**, **Actual**, **Splits**).

## Tech Stack

- **Framework:** Next.js 16 (App Router, Turbopack) · React 19 · TypeScript 5
- **State & Data:** Redux Toolkit + RTK Query (`src/store/api/apiSlice.ts`)
- **Forms & Validation:** React Hook Form · Zod
- **UI & Charts:** Tailwind CSS 4 · Recharts · Lucide React · Framer Motion · Decimal.js
- **Testing:** Vitest + React Testing Library + jsdom · Playwright (`e2e/`)

## Setup

1. Copy `.env.example` to `.env.local` and configure optional client-side values:
   - `NEXT_PUBLIC_GOOGLE_CLIENT_ID` (optional — enables Google Identity Services button on login/register)
   - `API_ORIGIN` (optional — backend origin for `/api/:path*` rewrite proxy; defaults to `http://localhost:8080`)
2. Install dependencies:

   ```bash
   npm ci
   ```

3. Run the development server (make sure the Spring Boot backend is running on `http://localhost:8080` or set `API_ORIGIN`):

   ```bash
   npm run dev
   ```

   Open `http://localhost:3000`.

## Scripts

| Command | Description |
|---|---|
| `npm run dev` | Start Next.js dev server on port 3000 |
| `npm run typecheck` | Generate Next.js route types, then type check (`next typegen && tsc --noEmit`) |
| `npm run lint` | Run ESLint across the workspace |
| `npm test` | Run Vitest unit and component tests |
| `npm run test:watch` | Run Vitest in watch mode |
| `npm run test:e2e` | Run Playwright end-to-end tests (`e2e/app.spec.ts`) |
| `npm run build` | Build optimized production bundle |
| `npm run start` | Serve production build (port 3000 by default) |
