// The site's Worker. Everything is static files (dist/, served by the assets binding) except
// /admin, the operator's dashboard: wrangler.jsonc's run_worker_first sends only /admin and
// /admin/* here, so the landing page, the app and the legal pages never run this code.
//
// /admin is behind Cloudflare Access, and auth.ts checks Access's pass again on every request.
// The page is rendered here with its data, so no admin code or data is in the public bundle.
import { adminEmail, type AuthEnv } from './auth.ts'
import { renderDashboard } from './dashboard.ts'
import { loadData } from './data.ts'

export interface Env extends AuthEnv {
  ASSETS: Fetcher
  ADMIN_DB?: Hyperdrive
  OPENROUTER_API_KEY?: string
}

const isAdminPath = (p: string) => p === '/admin' || p.startsWith('/admin/')

export default {
  async fetch(req: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(req.url)
    if (!isAdminPath(url.pathname)) return env.ASSETS.fetch(req)

    // Check first, for every /admin path, so nothing about the page leaks before it.
    const email = await adminEmail(req, env)
    if (!email) return plain(403, 'Not allowed.')
    if (req.method !== 'GET' && req.method !== 'HEAD') return plain(405, 'Method not allowed.')
    if (url.pathname !== '/admin') return plain(404, 'Not found.')

    const nonce = btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(16))))
    const data = await loadData(env, (p) => ctx.waitUntil(p))
    return new Response(renderDashboard(data, email, nonce), { headers: headers('text/html; charset=utf-8', nonce) })
  },
} satisfies ExportedHandler<Env>

function plain(status: number, text: string): Response {
  return new Response(text, { status, headers: headers('text/plain; charset=utf-8') })
}

// Nothing is cached anywhere, the page can't be framed or indexed, and only its own inline
// script and style (carrying the per-request nonce) run. Style attributes are allowed for the
// chart's SVG marks; they can't run code.
function headers(type: string, nonce?: string): Headers {
  const h = new Headers({
    'Content-Type': type,
    'Cache-Control': 'no-store',
    'X-Robots-Tag': 'noindex, nofollow',
    'Referrer-Policy': 'no-referrer',
    'X-Frame-Options': 'DENY',
    'X-Content-Type-Options': 'nosniff',
  })
  h.set('Content-Security-Policy', [
    "default-src 'none'",
    nonce ? `script-src 'nonce-${nonce}'` : "script-src 'none'",
    nonce ? `style-src 'nonce-${nonce}'` : "style-src 'none'",
    "style-src-attr 'unsafe-inline'",
    "img-src 'self'",
    "base-uri 'none'",
    "form-action 'none'",
    "frame-ancestors 'none'",
  ].join('; '))
  return h
}
