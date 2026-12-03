// Who may open /admin: Cloudflare Access decides (one-time PIN by email, an allow policy with the
// operator's address), and this file checks Access's signed pass on every request ("validate the
// JWT at the origin"). Without it the Worker's other address, workers.dev, which Access doesn't
// cover, would be open. No pass, a forged or expired one, one for another Access app, or an email
// not on the list → not admin. Same pattern as johanna-app's lib/admin-auth.ts.
//
// Config, all Worker secrets so nothing identifying is in this public repo:
// ACCESS_TEAM_DOMAIN (<team>.cloudflareaccess.com), ACCESS_AUD (the Access app's audience tag),
// ADMIN_EMAILS (comma-separated).
// Local only: ADMIN_DEV_BYPASS=1 in .dev.vars lets `wrangler dev` requests from this machine in.
// It needs a loopback client IP *and* a localhost URL; online, Cloudflare sets the real client IP,
// so it can't apply there even if the variable leaked.
import { createRemoteJWKSet, jwtVerify, type JWTVerifyGetKey } from 'jose'

export type AuthEnv = {
  ACCESS_TEAM_DOMAIN?: string
  ACCESS_AUD?: string
  ADMIN_EMAILS?: string
  ADMIN_DEV_BYPASS?: string
}

const PASS_HEADER = 'cf-access-jwt-assertion'
const LOOPBACK = new Set(['127.0.0.1', '::1'])
const LOCAL_HOSTS = new Set(['localhost', '127.0.0.1', '[::1]'])

// One key set per team and isolate; jose caches the keys and refetches when Cloudflare rotates them.
const keySets = new Map<string, JWTVerifyGetKey>()
function keysFor(team: string): JWTVerifyGetKey {
  let set = keySets.get(team)
  if (!set) {
    set = createRemoteJWKSet(new URL(`https://${team}/cdn-cgi/access/certs`))
    keySets.set(team, set)
  }
  return set
}

const bareHost = (v?: string) => v?.trim().replace(/^https?:\/\//, '').replace(/\/+$/, '') ?? ''

/** The admin's email if this request carries a valid Access pass for our app, else null. */
export async function adminEmail(req: Request, env: AuthEnv, keys?: JWTVerifyGetKey): Promise<string | null> {
  if (env.ADMIN_DEV_BYPASS === '1'
      && LOOPBACK.has(req.headers.get('cf-connecting-ip') ?? '')
      && LOCAL_HOSTS.has(new URL(req.url).hostname)) return 'dev@localhost'

  // Every refusal logs its reason (names and error codes only, never the pass or an email), so a
  // setup mistake shows up in the Worker's logs.
  const team = bareHost(env.ACCESS_TEAM_DOMAIN)
  const aud = env.ACCESS_AUD?.trim()
  const allowed = (env.ADMIN_EMAILS ?? '').split(',').map((e) => e.trim().toLowerCase()).filter(Boolean)
  const missing = [!team && 'ACCESS_TEAM_DOMAIN', !aud && 'ACCESS_AUD', !allowed.length && 'ADMIN_EMAILS'].filter(Boolean)
  if (missing.length) return refuse(`not configured: ${missing.join(', ')}`)
  const token = req.headers.get(PASS_HEADER)
  if (!token) return refuse('no Access pass on the request')

  try {
    const { payload } = await jwtVerify(token, keys ?? keysFor(team), {
      issuer: `https://${team}`,
      audience: aud,
      algorithms: ['RS256'],
      requiredClaims: ['exp', 'email'],  // jose only checks exp when it's present
    })
    const email = typeof payload.email === 'string' ? payload.email.toLowerCase() : ''
    return allowed.includes(email) ? email : refuse('email not on ADMIN_EMAILS')
  } catch (e) {
    // e.g. ERR_JWT_CLAIM_VALIDATION_FAILED aud: the claim's name, not its value.
    const err = e as { code?: string; claim?: string }
    return refuse(`pass rejected: ${err.code ?? 'unknown'}${err.claim ? ' ' + err.claim : ''}`)
  }
}

function refuse(reason: string): null {
  console.warn('admin: denied,', reason)
  return null
}

/** Ends the Access session (Cloudflare's logout endpoint on our own domain). */
export const LOGOUT_URL = '/cdn-cgi/access/logout'
