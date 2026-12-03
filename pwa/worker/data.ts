// The dashboard's data: the database as admin_reader (which can only call the admin.* functions,
// see supabase/migrations/20261203000000_admin_reader.sql) and OpenRouter's numbers for the key.
//
// The database is reached through Hyperdrive (binding ADMIN_DB), not a direct socket: Supabase's
// pooler uses Supabase's own CA, which a Worker's sockets can't be told to trust. Hyperdrive
// connects with sslmode verify-full against that CA (uploaded to the account as
// supabase-root-2021) and holds the admin_reader credentials, so they aren't a Worker secret. Each source has its own 5 s budget and fails alone: the page shows "unavailable" for
// its cards instead of an error page.
import postgres from 'postgres'

export type DayCount = { day: string; n: number }
export type Overview = {
  accounts: number; new7d: number; active7d: number; notesPerDay: DayCount[]
  dbBytes: number; errors7d: number; errors24h: number
}
export type Account = { email: string; joined: Date; lastActive: Date | null; notes: number }
export type FnError = { at: Date; fn: string; status: number; code: string | null }
export type Db = { overview: Overview; accounts: Account[]; errors: FnError[] }
// usageMonth: what the key (Naice Notes' only one) spent this calendar month. bought/balance: the
// OpenRouter account's credit; balance is what stops voice and scan when it reaches zero.
export type Credit = { usageMonth: number | null; bought: number | null; balance: number | null }
export type Data = { db: Db | null; credit: Credit | null }

const BUDGET_MS = 5000

export type DataEnv = { ADMIN_DB?: Hyperdrive; OPENROUTER_API_KEY?: string }

export async function loadData(env: DataEnv, waitUntil: (p: Promise<unknown>) => void): Promise<Data> {
  const [db, credit] = await Promise.all([
    env.ADMIN_DB ? within(loadDb(env.ADMIN_DB.connectionString, waitUntil), 'database') : missing('ADMIN_DB binding'),
    env.OPENROUTER_API_KEY ? within(loadCredit(env.OPENROUTER_API_KEY), 'openrouter') : missing('OPENROUTER_API_KEY'),
  ])
  return { db, credit }
}

async function missing(name: string): Promise<null> {
  console.warn(`admin: ${name} not set`)
  return null
}

// Resolves to null on error or timeout; logs the source and the error's code or name, never data.
async function within<T>(p: Promise<T>, source: string): Promise<T | null> {
  let timer: ReturnType<typeof setTimeout> | undefined
  const timeout = new Promise<never>((_, reject) => { timer = setTimeout(() => reject(new Error('timeout')), BUDGET_MS) })
  try {
    return await Promise.race([p, timeout])
  } catch (e) {
    const err = e as { code?: string; name?: string; message?: string }
    console.error(`admin: ${source} failed`, err.code ?? (err.message === 'timeout' ? 'timeout' : err.name ?? 'error'))
    return null
  } finally {
    if (timer !== undefined) clearTimeout(timer)
  }
}

async function loadDb(url: string, waitUntil: (p: Promise<unknown>) => void): Promise<Db> {
  // Hyperdrive's local endpoint: no TLS on this hop (it never leaves Cloudflare), one connection per request.
  const sql = postgres(url, { prepare: false, max: 1, connect_timeout: 5, idle_timeout: 1, fetch_types: false })
  try {
    const [o] = await sql`select admin.overview() as o`
    const accounts = await sql`select email, joined, last_active, notes from admin.accounts()`
    const errors = await sql`select at, fn, status, code from admin.recent_errors(5)`
    return {
      overview: toOverview(o.o),
      accounts: accounts.map((r) => ({
        email: String(r.email), joined: new Date(r.joined),
        lastActive: r.last_active ? new Date(r.last_active) : null, notes: Number(r.notes),
      })),
      errors: errors.map((r) => ({ at: new Date(r.at), fn: String(r.fn), status: Number(r.status), code: r.code == null ? null : String(r.code) })),
    }
  } finally {
    waitUntil(sql.end({ timeout: 1 }))
  }
}

export function toOverview(o: Record<string, unknown>): Overview {
  const days = Array.isArray(o.notes_per_day) ? o.notes_per_day as { day: unknown; n: unknown }[] : []
  return {
    accounts: Number(o.accounts), new7d: Number(o.new_7d), active7d: Number(o.active_7d),
    notesPerDay: days.map((d) => ({ day: String(d.day), n: Number(d.n) })),
    dbBytes: Number(o.db_bytes), errors7d: Number(o.errors_7d), errors24h: Number(o.errors_24h),
  }
}

// GET /api/v1/key describes the key it's called with (its spend this month); GET /api/v1/credits the
// account (credit bought and used). The key's own cap isn't shown: the balance runs out first.
async function loadCredit(key: string): Promise<Credit> {
  const get = async (path: string) => {
    const res = await fetch(`https://openrouter.ai/api/v1/${path}`, { headers: { Authorization: `Bearer ${key}` } })
    if (!res.ok) throw Object.assign(new Error('openrouter'), { code: `${path} http ${res.status}` })
    return ((await res.json()) as { data?: Record<string, unknown> }).data ?? {}
  }
  const [k, c] = await Promise.all([get('key'), get('credits')])
  return toCredit(k, c)
}

export function toCredit(k: Record<string, unknown>, c: Record<string, unknown>): Credit {
  const num = (v: unknown) => (typeof v === 'number' && Number.isFinite(v) ? v : null)
  const bought = num(c.total_credits), used = num(c.total_usage)
  return { usageMonth: num(k.usage_monthly), bought, balance: bought != null && used != null ? Math.max(0, bought - used) : null }
}
