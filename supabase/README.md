# Sync backend (Supabase)

Shared sections sync through a personal Supabase project. Everything server-side lives in
`migrations/`; RLS is the only security boundary, so the project URL and anon key are not
secrets (they still stay out of this repo — see `android/local.properties` and the Pages env vars).

## Test locally

No Supabase CLI or Docker needed — PGlite runs real Postgres in WASM, with a small stand-in for
Supabase's `auth` schema:

```bash
cd supabase/test && npm install && npm test        # VERBOSE=1 prints why each refusal failed
```

Expected-failure tests pass on *any* error, so after changing a policy or guard run with
`VERBOSE=1` and check each refusal fails for the intended reason, not a typo.

## Working with the live project

The CLI is pinned in the repo-root `package.json` (run `npm install` there once); `npx supabase`
from the repo root or `android/` uses that copy. Pinning keeps one fixed binary, so macOS's
"Always Allow" on the keychain prompt sticks until the version is bumped (then approve once more).
Don't run it from `pwa/`, which has its own `package.json` without the CLI and would fall back
to an unpinned npx download. It needs `npx supabase login` once — in a real terminal,
the browser flow fails without a TTY — plus `SUPABASE_PROJECT_REF` and `SUPABASE_DB_PASSWORD`
in the repo-root `.env` (git-ignored):

```bash
set -a && . ./.env && set +a
npx supabase db push --remote="$SUPABASE_PROJECT_REF" --dry-run      # then without --dry-run
npx supabase db query --remote="$SUPABASE_PROJECT_REF" --read-only "select …"
npx supabase db advisors --remote="$SUPABASE_PROJECT_REF"
npx supabase config diff --remote="$SUPABASE_PROJECT_REF"            # then config push
```

Hosted changes need `SUPABASE_YES=1` in the shell; the CLI ignores it in `.env` files. Read-only
queries run as `supabase_read_only_user`, which can't see triggers through `information_schema`
(use `pg_trigger`) or execute the auth hook.

**Never edit an applied migration.** Add a new file; `db push` only applies what's missing.

**Settings are in `config.toml`**, pulled from the project and pushed back with `config push`.
What's ours: `otp_length = 6`, Brevo SMTP, the two code templates, `email_sent = 30`, and `[auth.hook.before_user_created]` pointing at
`public.hook_before_user_created`. Everything else is Supabase's default.

**Advisors:** nine "security definer function executable" warnings remain on purpose:
`create_shared_space`, `invite_to_space`, `share_section`, `unshare_section`, `leave_space`,
`space_people`, `my_invite_link` are callable by signed-in users because that is their job; each checks
the caller itself. `invite_link_valid` and `redeem_invite_link` are callable without a session too:
the invite page runs before sign-up, and a valid link code is the permission. "Leaked password protection" doesn't apply — sign-in is by emailed code only. RLS helpers live in the `private` schema so they aren't exposed as RPCs.

## One-time project setup (done 2026-11-11)

1. Project in an EU region (Frankfurt), free tier.
2. `migrations/*.sql` applied with `db push`; settings with `config push`.
3. Email sign-up stays **on** — the hook does the gating; turning sign-ups off would block
   invited users too.
4. **Email goes out through Brevo** (EU; its DPA is Appendix 3 of its terms). The domain must be
   authenticated there before `config push` (DKIM, `_dmarc`, SPF `include:spf.brevo.com` at
   Cloudflare, DNS only), or every sign-in email fails. Brevo adds an open pixel to every email,
   SMTP included, and it can't be switched off: "Anonymous email tracking" and per-contact tracking
   consent (unknown → not tracked) are on, the `X-Mailin-Track*` headers are ignored. See the
   email item in `docs/legal/README.md`. `SMTP_USER` (the Brevo SMTP
   login, not the account email), `SMTP_PASS` (an SMTP key, which can only send — not an API key,
   which opens the whole account) and `SMTP_FROM` (the `noreply@` address on our domain) live in `.env`,
   referenced as `env(…)` in `config.toml`. Until 2026-11 this was a Gmail app password. Custom
   SMTP is what makes the templates editable on the free tier — without it the API answers 400 and
   the default emails carry only a link. Both `confirmation` (first sign-in) and `magic_link`
   (later ones) use `templates/sign-in-code.html`, which shows `{{ .Token }}`: the apps sign in
   with the code, never the link, because on iOS a link opens Safari, not the installed PWA.
   Revoking the SMTP key stops all login emails. Rate limit raised to 30 emails/hour; Brevo's free plan caps at 300/day, after which codes stop until the next day.
5. Site URL = the PWA's live URL (Cloudflare Workers, see `pwa/wrangler.jsonc`). Local dev
   ports are allowed as additional redirect URLs.
6. First user (done): `insert into public.space_invites (email) values ('<email>');` Then sign in,
   create the household with `create_shared_space`, and invite the partner with `invite_to_space`.
   Note the account is created when the code is *requested*, not when it's entered.

## Invite email (Edge Function `send-invite`)

`functions/send-invite/index.ts` emails the person a section was just shared with. Both apps call
it right after `share_section` succeeds; it's best-effort, so a failed email never undoes a share.
It runs as the caller (their JWT, RLS applies) and only sends when the caller owns the section's
shared space **and** the address is already in it (member or open invite, via `space_people()`), so
it can't be used to mail arbitrary addresses. Mail goes through the same Brevo SMTP key as the
sign-in codes, on port 465 (Edge Functions block 25 and 587).

```bash
set -a && . ./.env && set +a
npx supabase secrets set --remote="$SUPABASE_PROJECT_REF" SMTP_USER="$SMTP_USER" SMTP_PASS="$SMTP_PASS" SMTP_FROM="$SMTP_FROM"   # once
npx supabase functions deploy send-invite --remote="$SUPABASE_PROJECT_REF" --use-api                    # no Docker needed
```

Without the secrets the function answers 502 and the apps carry on (the share still worked).

## Invite links

Every account has one personal link, `https://naice-notes.com/invite/#<code>`, reusable (group chats), no
limit, no expiry. `my_invite_link()` returns the caller's code and makes one on first use. The link
opens the landing page in invite mode (code kept in sessionStorage); "Accept your invite" leads to
the app's **Create your account** screen, which checks it with `invite_link_valid(code)` and, once the
newcomer has typed an email, calls `redeem_invite_link(code, email)` before asking for the sign-in
code. Both work without a session. **Sign in** skips the redeem; it still can't create an account for
an address that isn't invited, because the hook refuses it.
Redeeming adds an account-only row to `space_invites` (`space_id` null, `invited_by` = link owner,
`via_link`), so the sign-up hook and `handle_new_user` gate and accept exactly as for email invites.
For an address that already has an account it does nothing and returns the same as for a new one; an
open invite already in place stays with whoever made it. The code sits after the
`#`, so it never reaches Cloudflare or a link-preview fetcher.

Who invited whom, never shown in the app:

```sql
select i.email, u.email as invited_by, i.accepted_at from public.space_invites i
left join auth.users u on u.id = i.invited_by where i.via_link is not null order by i.created_at desc;
```

A leaked link (posted publicly): `update public.invite_links set disabled_at = now() where code = '…';`
This also removes the invites it let in that weren't used yet. The owner's next "Share invite link"
makes a new one; the old one shows "doesn't work anymore".

New accounts also get two example lists, Groceries and Household, written by `handle_new_user` in the
new personal space (keys `a0…`, brand coral, one note due in 2 days, two repeating). They sync like
any other list.

## Delete account (Edge Function `delete-account`)

`functions/delete-account/index.ts` deletes the caller's auth user; the body must be
`{"confirm": "DELETE"}`. The database does the rest: spaces the user created (personal and the shared
ones they own) go with their sections and notes, memberships and the invite link go, notes they added
to other people's lists stay without author, and a trigger removes invites by their email address.
Members of a deleted shared space drop it on their next pull. Uses `SUPABASE_SERVICE_ROLE_KEY`, which
Edge Functions get automatically; no secret to set.

```bash
npx supabase functions deploy delete-account --remote="$SUPABASE_PROJECT_REF" --use-api
```

## Recipe scan (Edge Function `scan-recipe`)

`functions/scan-recipe/index.ts` reads the ingredient list off a recipe photo for both apps. They send
`{"image": "<base64 JPEG, ≤1024 px>"}` with the user's session and get back `{"ingredients": [...]}`,
which they show for review and then add as ordinary items. Nothing is stored here. Only signed-in
users can call it, and sign-up is invite-only, so it can't be used as an open proxy to the model.

The model is reached through OpenRouter (`google/gemini-3.5-flash-lite` on Vertex by default, set
`RECIPE_SCAN_MODEL` to override). That costs about $0.001 per scan. The model must have an
endpoint the account's ZDR setting allows: `gemini-2.5-flash` exists only on AI Studio and fails
with 404 "ZDR violation", which the function logs. The API key is the secret
`OPENROUTER_API_KEY`, kept in the root `.env` like the SMTP ones:

```bash
set -a && . ./.env && set +a
SUPABASE_YES=1 npx supabase secrets set --remote="$SUPABASE_PROJECT_REF" OPENROUTER_API_KEY="$OPENROUTER_API_KEY"   # once
SUPABASE_YES=1 npx supabase functions deploy scan-recipe --remote="$SUPABASE_PROJECT_REF" --use-api
```

Without the key the function answers 502 and the apps show "Scan failed". Each call logs model,
provider and token usage, but never the image or the extracted text.

Privacy is set on the OpenRouter account, not per request:
- Zero Data Retention is on for all models.
- Google is set to "Allow Safety Retention", because "ZDR only" makes most Gemini models
  unavailable. With that setting OpenRouter routes to Vertex, which may keep requests to detect
  abuse but doesn't train on them.
- Requests also send `data_collection: "deny"`.
- Give the key a credit limit, so a leaked key can't run up a bill.

## Voice notes (Edge Function `voice-notes`)

`functions/voice-notes/index.ts` turns a voice memo into proposed changes to the user's lists. The
apps send the recording (base64, as their MediaRecorder makes it: `m4a` from Safari and Android, `webm` from
Chrome, ≤ 2 min at 32 kbps) plus every list and note under short refs (`s1`, `i1`, not ids), today's
local date and the open list:

```json
{ "audio": "…", "format": "m4a", "today": "2026-11-27", "weekday": "Friday", "current": "s2",
  "lists": [{ "ref": "s1", "name": "Einkauf", "emoji": "🛒",
              "items": [{ "ref": "i1", "text": "Milch", "checked": true, "due": null, "repeatWeeks": null }] }] }
```

and get back a proposal: `transcript`, `newLists` (refs `n1`…), `add` (to a list or new-list ref,
with optional `due` YYYY-MM-DD and `repeatWeeks` 1–52), `check` and `uncheck` (note refs) and
`schedule` (new due/repeat for a note). The function drops every op whose ref wasn't in the request,
bad dates, and adds that already exist in their list (an existing ticked-off note is unticked
instead). The apps show the proposal for review and apply what the user keeps locally, so it syncs
like any other edit. Nothing is stored here. The pure logic is in `core.ts`, tested by
`core.test.ts` (`deno test supabase/functions/`, part of `cd supabase/test && npm test`).

The model is `google/gemini-3.8-flash` through OpenRouter (set `VOICE_NOTES_MODEL` to override),
with the same key and account privacy settings as recipe scan below. Measured: about $0.006 and
7 s for a one-minute memo, $0.002 and 3 s for a short one. 3.5 Flash Lite was cheaper but mixed up
languages and invented notes on English memos against German lists. Deploy:

```bash
set -a && . ./.env && set +a
SUPABASE_YES=1 npx supabase functions deploy voice-notes --remote="$SUPABASE_PROJECT_REF" --use-api
```

Privacy: unlike a scan, the request carries all the user's lists, including shared lists' notes
written by other members. It goes to the model under the same ZDR settings and is never logged;
each call logs model, provider, token usage, audio size and how many ops of each kind came back.
Note texts are data the prompt can't fully fence off, so a note crafted by a shared-list member can
at most steer the proposal for the lists in that request, which the user still reviews before applying.

## Admin dashboard (`admin_reader`, `function_errors`)

The site Worker's `/admin` page (see `pwa/CLAUDE.md`) reads the database as **`admin_reader`**
(`migrations/20261203000000_admin_reader.sql`). That login can only execute `admin.overview()`,
`admin.accounts()` and `admin.recent_errors()`. They return totals, per-day counts and email
addresses masked in SQL (`m•••@gmail.com`). It can't read any table, so a leaked password exposes
no note, list name or full address. The `admin` schema isn't in `api.schemas`, so the API doesn't
expose it. Connection limit 3, statement timeout 5 s.

The password is not in the repo. Set it once after `db push`: generate one with `openssl rand -hex 32`
(hex, so it needs no escaping in a URL), then run in the dashboard's SQL editor:
`alter role admin_reader with password '<PASSWORD>';`, then put the same password into the Worker's
Hyperdrive config `naice-admin` (see `pwa/CLAUDE.md`). It connects to the pooler's **session** port
(5432) as `admin_reader.<ref>`. The pooler's certificate comes from Supabase's own CA
(Project Settings → Database → SSL Configuration), so a client must trust that CA to verify it.

**`function_errors`**: the four Edge Functions record each failed request there
(`functions/_shared/log-error.ts`): function, HTTP status, a short code such as `upstream 429 Google Vertex`
or `smtp 421`. Never a message, user id or request. RLS on and no policies, so only the
service role writes it and only `admin.recent_errors()` reads it. A pg_cron job deletes rows older than
30 days. After changing a function, deploy it as usual; the helper is bundled with each.

## Sync contract (for both clients)

- **Push:** upsert by client-generated `id` (`Prefer: resolution=merge-duplicates`). Never send
  `rev`, `updated_at` or `created_by` — triggers own them. Deleting = setting `deleted_at`.
- **Pull:** `rev > cursor - 200`, apply idempotently, cursor = max `rev` seen. The overlap exists
  because sequence values are handed out before commit, so a lower rev can become visible late.
- **Horizon:** if `cursor < sync_horizon.min_rev`, tombstones you never saw were purged — do a
  full resync for the space.
- **Spaces change too.** List `spaces` on every pull. A space not seen before has existing rows
  with old revs that a rev-based pull never returns — read it in full. A space that disappeared
  will never send another change — delete its rows locally. (`pwa/src/data/sync.ts` does both.)
- **Clients never move a row between spaces.** Items: the server rejects it. Sections: the server
  silently keeps its own `space_id`, so an upsert from a device that hasn't pulled a share yet
  still lands. Sections change space only through `share_section` / `unshare_section`, which
  bump revs so every device notices (unshare also bumps the section's items, because a device
  that drops the vanished shared space must pull them back in).
- **Sharing is per section.** Each shared section has its own shared space, owned by whoever
  shared it (`spaces.created_by`). Owner-only: tombstoning the section, adding sections to the
  space, inviting, unsharing. Members edit everything else and can `leave_space`. Server calls
  are online-only: sync before (push local edits) and after (pull the move).
  `space_people()` lists members with emails, plus open invites.
- **`sort_key` is `collate "C"`** — byte order, the same as Kotlin and JS string comparison.
  Postgres' default collation orders case differently and the clients would disagree.
- Times the clients own (`created_at`, `due_at`) are epoch millis, as on Android.
