// Emails the person a section was just shared with. Called by both apps right after
// share_section succeeds; best-effort — the share stands whether or not this lands.
//
// Not an open mailer: it runs as the caller (their JWT, so RLS applies) and only sends when
//   * the caller owns the shared space the section is in, and
//   * the address is already in that space — a member or an open invite (space_people()).
// So it can only ever email someone the caller has just been allowed to share with.
//
// Mail goes out through Brevo with the same SMTP key as the sign-in codes (secrets SMTP_USER /
// SMTP_PASS / SMTP_FROM — see supabase/README.md). Port 465: Edge Functions block 25 and 587.
import { createClient } from 'npm:@supabase/supabase-js@2'
import nodemailer from 'npm:nodemailer@6'
import { logError } from '../_shared/log-error.ts'

const SITE = 'https://naice-notes.com'
// Invited people never saw the site, so the first email has to say where their address came from
// and link the privacy policy (Art. 14(3)(b) GDPR). Don't deploy before this page is live.
const PRIVACY = `${SITE}/privacy/`
// The landing page is at /, the app at /app/: invited people go straight to the sign-in screen.
const APP = `${SITE}/app/`

const cors = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, 'Content-Type': 'application/json' } })
}

function escape(s: string) {
  return s.replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]!)
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: cors })
  if (req.method !== 'POST') return reply(405, { error: 'POST only' })

  const authorization = req.headers.get('Authorization') ?? ''
  const sb = createClient(Deno.env.get('SUPABASE_URL')!, Deno.env.get('SUPABASE_ANON_KEY')!, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false },
  })
  const { data: { user } } = await sb.auth.getUser(authorization.replace(/^Bearer\s+/i, ''))
  if (!user) return reply(401, { error: 'not signed in' })

  let sectionId: string, to: string
  try {
    const body = await req.json()
    sectionId = String(body.section_id ?? '')
    to = String(body.email ?? '').trim().toLowerCase()
  } catch {
    return reply(400, { error: 'bad request' })
  }
  if (!sectionId || !to) return reply(400, { error: 'section_id and email are required' })
  if (to === user.email?.toLowerCase()) return reply(400, { error: 'that is your own address' })

  // All three reads run as the caller, so they only see what RLS lets them see.
  const { data: section } = await sb.from('sections').select('name, space_id').eq('id', sectionId).maybeSingle()
  if (!section) return reply(404, { error: 'section not found' })
  const { data: space } = await sb.from('spaces').select('kind, created_by').eq('id', section.space_id).maybeSingle()
  if (!space || space.kind !== 'shared' || space.created_by !== user.id) return reply(403, { error: 'not your shared section' })
  const { data: people, error: peopleError } = await sb.rpc('space_people')
  if (peopleError) {
    logError('send-invite', 500, `people ${peopleError.code ?? ''}`.trim())
    return reply(500, { error: peopleError.message })
  }
  const person = (people as { space_id: string; email: string; joined: boolean }[])
    .find((p) => p.space_id === section.space_id && p.email === to)
  if (!person) return reply(403, { error: 'that address is not in this section' })

  const from = user.email ?? 'Someone'
  // The name is chosen by the inviter and lands in the subject and plain text: keep it short.
  const raw = String(section.name ?? '')
  const name = raw.length > 80 ? `${raw.slice(0, 79)}…` : raw
  const subject = `${from} shared "${name}" with you`
  const steps = person.joined
    ? `You will find it in your sections: ${APP}`
    : `Sign up with your email address to check the notes: ${APP}`
  const text = `Hey there 👋\n\n${from} shared the section "${name}" with you in Naice Notes.\n\n${steps}\n\nOn an iPhone: open it in Safari, then Share → Add to Home Screen to keep it like an app.\n\n—\nYou got this email because ${from} entered your address in Naice Notes to share a list with you. How your address is used, and how to have it deleted: ${PRIVACY}`
  const html = `<div style="font-family:-apple-system,Segoe UI,Roboto,sans-serif;font-size:16px;line-height:1.5;color:#1b1b1f;max-width:480px">
<p>Hey there 👋</p>
<p><b>${escape(from)}</b> shared the section <b>“${escape(name)}”</b> with you in Naice Notes.</p>
<p>${person.joined
    ? `You will find it in your sections.`
    : `Sign up with your email address to check the notes.`}</p>
<p><a href="${APP}" style="display:inline-block;background:#1b1b1f;color:#fff;text-decoration:none;padding:10px 18px;border-radius:10px">Open Naice Notes</a></p>
<p style="color:#666;font-size:14px">On an iPhone: open it in Safari, then Share → Add to Home Screen to keep it like an app.</p>
<p style="color:#666;font-size:13px;border-top:1px solid #e5e5e5;padding-top:12px">You got this email because ${escape(from)} entered your address in Naice Notes to share a list with you. <a href="${PRIVACY}" style="color:#666">How your address is used, and how to have it deleted</a>.</p>
</div>`

  const smtpUser = Deno.env.get('SMTP_USER'), smtpPass = Deno.env.get('SMTP_PASS'), sender = Deno.env.get('SMTP_FROM')
  if (!smtpUser || !smtpPass || !sender) {
    console.error('send-invite: mail not configured (SMTP_USER / SMTP_PASS / SMTP_FROM)')
    logError('send-invite', 500, 'not configured')
    return reply(500, { error: 'mail not configured' })
  }

  try {
    const transport = nodemailer.createTransport({
      host: 'smtp-relay.brevo.com',
      port: 465,
      secure: true,
      auth: { user: smtpUser, pass: smtpPass },
    })
    await transport.sendMail({
      from: `"Naice Notes" <${sender}>`,
      to,
      replyTo: from,
      subject,
      text,
      html,
    })
  } catch (e) {
    // Only the code: SMTP rejection texts can contain the recipient's address.
    const err = e as { code?: unknown; responseCode?: unknown }
    console.error('send-invite: mail failed', JSON.stringify({ code: String(err?.code ?? ''), responseCode: Number(err?.responseCode) || null }))
    logError('send-invite', 502, `smtp ${Number(err?.responseCode) || String(err?.code ?? '')}`.trim())
    return reply(502, { error: 'could not send the email' })
  }
  return reply(200, { sent: true })
})
