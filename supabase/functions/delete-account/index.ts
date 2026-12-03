// Deletes the caller's account. Both apps call it from Account → Delete account, after the user
// typed DELETE; the body has to say so too, so a stray request with a valid session can't.
//
// Deleting the auth user cascades in the database (see migrations/20261129000000_invite_links.sql):
// the personal space and every shared space the user created, with their sections and notes, are
// hard-deleted; memberships and the invite link go; notes the user added to other people's lists
// stay, without author; invites by email address are removed by a trigger. Other members' devices
// drop a vanished shared space on their next pull (sync contract in supabase/README.md).
//
// Needs the service-role key, which Edge Functions get as SUPABASE_SERVICE_ROLE_KEY. It never
// leaves this function and is only used for the one admin call, on the id from the verified token.
import { createClient } from 'npm:@supabase/supabase-js@2'
import { logError } from '../_shared/log-error.ts'

const cors = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, 'Content-Type': 'application/json' } })
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: cors })
  if (req.method !== 'POST') return reply(405, { error: 'POST only' })

  const url = Deno.env.get('SUPABASE_URL')!
  const authorization = req.headers.get('Authorization') ?? ''
  const sb = createClient(url, Deno.env.get('SUPABASE_ANON_KEY')!, { auth: { persistSession: false } })
  const { data: { user } } = await sb.auth.getUser(authorization.replace(/^Bearer\s+/i, ''))
  if (!user) return reply(401, { error: 'not signed in' })

  let confirm = ''
  try {
    confirm = String((await req.json())?.confirm ?? '')
  } catch {
    return reply(400, { error: 'bad request' })
  }
  if (confirm !== 'DELETE') return reply(400, { error: 'not confirmed' })

  const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')
  if (!serviceKey) {
    console.error('delete-account: SUPABASE_SERVICE_ROLE_KEY missing')
    logError('delete-account', 500, 'not configured')
    return reply(500, { error: 'not configured' })
  }
  const admin = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } })
  const { error } = await admin.auth.admin.deleteUser(user.id)
  if (error) {
    // Status and code only: the message can name the user.
    console.error('delete-account: failed', JSON.stringify({ status: error.status ?? null, code: error.code ?? null }))
    logError('delete-account', 500, `delete ${error.code ?? error.status ?? ''}`.trim())
    return reply(500, { error: 'could not delete the account' })
  }
  return reply(200, { deleted: true })
})
