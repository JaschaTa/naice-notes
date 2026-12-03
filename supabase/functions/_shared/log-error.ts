// Records a failed request for the admin page (public.function_errors, see
// migrations/20261203000000_admin_reader.sql): the function, the HTTP status it answered and a
// short code. Never a message, a user id or the request: upstream messages can echo user data.
//
// Best effort and off the reply's path: the insert runs in the background (EdgeRuntime.waitUntil
// keeps it alive after the response), gives up after 3 s, and a failure only costs this one row.
import { createClient } from 'npm:@supabase/supabase-js@2'

type Runtime = { waitUntil(p: Promise<unknown>): void }

export function logError(fn: string, status: number, code?: string | number | null): void {
  const url = Deno.env.get('SUPABASE_URL'), key = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')
  if (!url || !key) return
  const row = { fn, status, code: code == null || code === '' ? null : String(code).slice(0, 80) }
  const insert = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } })
    .from('function_errors').insert(row).abortSignal(AbortSignal.timeout(3000))
  const done = Promise.resolve(insert).then(({ error }) => { if (error) console.error('log-error: insert failed', error.code ?? null) },
          () => console.error('log-error: insert failed'))
  ;(globalThis as { EdgeRuntime?: Runtime }).EdgeRuntime?.waitUntil(done)
}
