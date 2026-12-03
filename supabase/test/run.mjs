// Runs the migrations against PGlite (real Postgres in WASM) with a minimal stand-in for
// Supabase's auth schema, then checks RLS, triggers and the invite flow.
// Usage: cd supabase/test && npm install && npm test
import { PGlite } from '@electric-sql/pglite'
import { readFileSync, readdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const here = dirname(fileURLToPath(import.meta.url))
const migrationsDir = join(here, '..', 'migrations')

const SUPABASE_STUB = `
  create role anon nologin;
  create role authenticated nologin;
  create role supabase_auth_admin nologin;
  create role service_role nologin bypassrls;
  create schema auth;
  create table auth.users (id uuid primary key default gen_random_uuid(), email text,
    created_at timestamptz not null default now(), last_sign_in_at timestamptz, deleted_at timestamptz,
    email_confirmed_at timestamptz default now());
  create table auth.sessions (id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users (id) on delete cascade,
    created_at timestamptz default now(), updated_at timestamptz default now(), refreshed_at timestamp);
  create function auth.uid() returns uuid language sql stable as
    $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
  grant usage on schema auth to anon, authenticated;
  grant execute on function auth.uid() to anon, authenticated;
  grant usage on schema public to anon, authenticated;
  create publication supabase_realtime;
`

const db = new PGlite()
await db.exec(SUPABASE_STUB)
for (const f of readdirSync(migrationsDir).filter((f) => f.endsWith('.sql')).sort()) {
  await db.exec(readFileSync(join(migrationsDir, f), 'utf8'))
}

let failures = 0
let passes = 0
const ok = (cond, name) => {
  if (cond) passes++
  else { failures++; console.error(`FAIL  ${name}`) }
}

/** Run as a signed-in user (or anon when uid is null), always resetting afterwards. */
async function as(uid, sql, params = []) {
  await db.exec(uid ? `set role authenticated; set request.jwt.claim.sub = '${uid}';`
                    : `set role anon; set request.jwt.claim.sub = '';`)
  try { return await db.query(sql, params) } finally { await db.exec('reset role; reset request.jwt.claim.sub;') }
}
async function fails(uid, sql, params, name) {
  try { await as(uid, sql, params); ok(false, `${name} (expected an error)`) }
  catch (e) { ok(true, name); if (process.env.VERBOSE) console.log(`  ${name}: ${e.message}`) }
}
/** Run as a database role that isn't a signed-in user (admin_reader, service_role). */
async function asRole(role, sql, params = []) {
  await db.exec(`set role ${role}`)
  try { return await db.query(sql, params) } finally { await db.exec('reset role') }
}
async function roleFails(role, sql, name) {
  try { await asRole(role, sql); ok(false, `${name} (expected an error)`) }
  catch (e) { ok(true, name); if (process.env.VERBOSE) console.log(`  ${name}: ${e.message}`) }
}
const one = async (sql, params = []) => (await db.query(sql, params)).rows[0]
const hook = async (email) => (await one(
  `select public.hook_before_user_created($1::jsonb) as r`, [JSON.stringify({ user: { email } })])).r
const createUser = async (email) => (await one(
  `insert into auth.users (email) values ($1) returning id`, [email])).id
const uuid = async () => (await one('select gen_random_uuid() as id')).id
const now = Date.now()

// ── Invite allowlist ──
ok((await hook('a@example.com')).error?.http_code === 403, 'uninvited email is refused')
await db.query(`insert into public.space_invites (email) values ('a@example.com')`)
ok(Object.keys(await hook('A@Example.com')).length === 0, 'bootstrap invite admits, case-insensitively')

// ── First user ──
const A = await createUser('A@example.com')
const aSpaces = (await as(A, `select kind from public.spaces`)).rows
ok(aSpaces.length === 1 && aSpaces[0].kind === 'personal', 'first login creates one personal space')
ok((await one(`select accepted_at from public.space_invites where email='a@example.com'`)).accepted_at,
  'bootstrap invite marked accepted')
ok((await hook('a@example.com')).error, 'an accepted invite no longer admits')

const H = (await as(A, `select public.create_shared_space('Household') as id`)).rows[0].id
const aPersonal = (await as(A, `select id from public.spaces where kind='personal'`)).rows[0].id

// ── Inviting the partner ──
await as(A, `select public.invite_to_space($1, ' B@Example.com ')`, [H])
ok(Object.keys(await hook('b@example.com')).length === 0, 'invited partner is admitted')
const B = await createUser('b@example.com')
const bSpaces = (await as(B, `select kind from public.spaces order by kind`)).rows.map((r) => r.kind)
ok(bSpaces.join() === 'personal,shared', 'partner lands in household + own personal space')
ok((await as(B, `select * from public.space_members where space_id=$1`, [H])).rows.length === 2,
  'partner sees both household members')

// Outsider: created directly, bypassing the hook, to test RLS in isolation.
const C = await createUser('c@example.com')
await fails(C, `select public.invite_to_space($1, 'x@example.com')`, [H], 'outsider cannot invite into household')
await fails(A, `select public.invite_to_space($1, 'x@example.com')`, [aPersonal], 'personal space cannot be shared')

// Inviting someone who already has an account joins them immediately.
await as(A, `select public.invite_to_space($1, 'c@example.com')`, [H])
ok((await as(C, `select 1 from public.spaces where id=$1`, [H])).rows.length === 1, 'existing user joins on invite')
await db.query(`delete from public.space_members where space_id=$1 and user_id=$2`, [H, C])

// ── Content & RLS ──
const sH = await uuid(), sP = await uuid(), sH2 = await uuid()
await as(A, `insert into public.sections (id, space_id, name, color, sort_key, created_at)
             values ($1,$2,'Groceries',-1,'a0',$4), ($3,$5,'Private',-1,'a0',$4), ($6,$2,'Household',-1,'a1',$4)`,
  [sH, H, sP, now, aPersonal, sH2])
const i1 = await uuid()
await as(A, `insert into public.items (id, section_id, text, sort_key, created_at, rev)
             values ($1,$2,'Milk','a0',$3, 1)`, [i1, sH, now])

// Every account starts with its own example lists; these checks look past them.
const notOwn = `space_id not in (select id from public.spaces where kind = 'personal' and created_by = auth.uid())`
const bSections = (await as(B, `select name from public.sections where ${notOwn} order by name`)).rows.map((r) => r.name)
ok(bSections.join() === 'Groceries,Household', 'partner sees shared sections, not A\'s private one')
ok((await as(B, `select text from public.items where section_id = $1`, [sH])).rows[0]?.text === 'Milk', 'partner sees shared items')
ok((await as(C, `select * from public.sections where ${notOwn}`)).rows.length === 0, 'outsider sees no sections')
ok((await as(C, `select * from public.items where private.section_space(section_id) not in
                 (select id from public.spaces where kind = 'personal' and created_by = auth.uid())`)).rows.length === 0,
  'outsider sees no items')
await fails(null, `select * from public.items`, [], 'anon cannot read items')
await fails(C, `insert into public.items (id, section_id, text, sort_key, created_at) values ($1,$2,'x','a',0)`,
  [await uuid(), sH], 'outsider cannot insert into household section')

// Outsider upserting over an existing id must not take it over.
await fails(C, `insert into public.sections (id, space_id, name, color, sort_key, created_at)
                values ($1, (select id from public.spaces where kind='personal'), 'Hijack', 0, 'a', 0)
                on conflict (id) do update set name = excluded.name`, [sH], 'outsider cannot upsert over a foreign row')

const item = await one(`select rev, created_by from public.items where id=$1`, [i1])
ok(item.created_by === A, 'created_by defaults to the caller')
ok(Number(item.rev) > 1, 'client-supplied rev is overwritten')

await as(B, `update public.items set is_checked = true, created_by = $2 where id = $1`, [i1, B])
const after = await one(`select rev, created_by, is_checked from public.items where id=$1`, [i1])
ok(after.is_checked && Number(after.rev) > Number(item.rev), 'partner edit lands and bumps rev')
ok(after.created_by === A, 'created_by cannot be rewritten')

await fails(B, `delete from public.items where id=$1`, [i1], 'hard delete is not allowed')

// ── Space boundaries ──
await as(A, `update public.sections set space_id=$2, name='Groceries' where id=$1`, [sH, aPersonal])
ok((await one(`select space_id from public.sections where id=$1`, [sH])).space_id === H,
  'a client write cannot change a section\'s space (server keeps its own)')
await fails(A, `update public.items set section_id=$2 where id=$1`, [i1, sP], 'item cannot move to another space')
await as(A, `update public.items set section_id=$2 where id=$1`, [i1, sH2])
ok((await one(`select section_id from public.items where id=$1`, [i1])).section_id === sH2,
  'item can move within the same space')

// ── Tombstones ──
await as(A, `update public.sections set deleted_at = now() where id=$1`, [sH2])
ok((await one(`select deleted_at from public.items where id=$1`, [i1])).deleted_at,
  'tombstoning a section tombstones its items')
await as(A, `insert into public.items (id, section_id, text, sort_key, created_at) values ($1,$2,'Milk','a0',$3)
             on conflict (id) do update set deleted_at = null, section_id = excluded.section_id`, [i1, sH, now])
ok((await one(`select deleted_at from public.items where id=$1`, [i1])).deleted_at === null,
  'upsert revives a tombstoned item')

// ── Ordering: byte order, matching Kotlin/JS string comparison ──
for (const k of ['a', 'B', 'Zz', 'a0']) {
  await as(A, `insert into public.items (id, section_id, text, sort_key, created_at) values ($1,$2,$3,$3,0)`,
    [await uuid(), sH, k])
}
const keys = (await as(A, `select sort_key from public.items where section_id=$1 and text <> 'Milk' order by sort_key`, [sH]))
  .rows.map((r) => r.sort_key)
ok(keys.join() === ['a', 'B', 'Zz', 'a0'].sort().join(), `sort_key orders bytewise (got ${keys})`)

// ── Helpers are not part of the API ──
await fails(B, `select public.section_space($1)`, [sH], 'section_space is not callable from public')
await fails(B, `select public.is_member($1)`, [H], 'is_member is not callable from public')

// ── Renaming spaces: owner only ──
await as(B, `update public.spaces set name = 'Ours' where id = $1`, [H])
ok((await one(`select name from public.spaces where id=$1`, [H])).name === 'Household', 'member cannot rename a space')
await as(A, `update public.spaces set name = 'Home' where id = $1`, [H])
ok((await one(`select name from public.spaces where id=$1`, [H])).name === 'Home', 'owner can rename a space')

// ── Per-section sharing ──
// D is new: invited only through share_section. B already has an account.
const sG = await uuid()
await as(A, `insert into public.sections (id, space_id, name, color, sort_key, created_at)
             values ($1,$2,'Garden',-1,'b0',$3)`, [sG, aPersonal, now])
const gItem = await uuid()
await as(A, `insert into public.items (id, section_id, text, sort_key, created_at) values ($1,$2,'Seeds','a0',$3)`,
  [gItem, sG, now])
const gRev0 = Number((await one(`select rev from public.items where id=$1`, [gItem])).rev)

await fails(B, `select public.share_section($1, 'd@example.com')`, [sG], 'cannot share someone else\'s section')
await fails(A, `select public.share_section($1, 'a@example.com')`, [sG], 'cannot share with yourself')
await fails(A, `select public.share_section($1, 'not-an-email')`, [sG], 'share needs a real email')
ok((await one(`select space_id from public.sections where id=$1`, [sG])).space_id === aPersonal,
  'a refused share leaves the section where it was')

const G = (await as(A, `select public.share_section($1, 'b@example.com') as s`, [sG])).rows[0].s
ok(G !== aPersonal && (await one(`select kind from public.spaces where id=$1`, [G])).kind === 'shared',
  'sharing moves the section into a new shared space, same id')
ok((await as(B, `select name from public.sections where id=$1`, [sG])).rows[0]?.name === 'Garden',
  'existing user sees the shared section at once')
ok((await as(B, `select text from public.items where section_id=$1`, [sG])).rows[0]?.text === 'Seeds',
  'and its notes')
ok((await as(C, `select 1 from public.sections where id=$1`, [sG])).rows.length === 0, 'outsider still sees nothing')

await as(A, `select public.share_section($1, 'D@example.com')`, [sG])
ok(Object.keys(await hook('d@example.com')).length === 0, 'sharing with a new email admits them')
const people = (await as(B, `select email, role, joined from public.space_people() where space_id=$1 order by email`, [G])).rows
ok(people.map((p) => `${p.email}:${p.role}:${p.joined}`).join() ===
  'a@example.com:owner:true,b@example.com:member:true,d@example.com:member:false',
  `space_people lists owner, members and open invites (got ${people.map((p) => p.email)})`)
ok((await as(C, `select * from public.space_people()`)).rows.length === 0, 'outsider sees no people')

// Member rights: edit yes; delete, add sections, invite no.
// Clients push edits as upserts, carrying every column — including a stale space_id.
await as(B, `insert into public.sections (id, space_id, name, color, sort_key, created_at)
             values ($1,$2,'Garden 🌱',-1,'b0',0)
             on conflict (id) do update set name = excluded.name, space_id = excluded.space_id`, [sG, aPersonal])
const renamed = await one(`select name, space_id from public.sections where id=$1`, [sG])
ok(renamed.name === 'Garden 🌱', 'member can rename through an upsert')
ok(renamed.space_id === G, 'a stale space_id in the upsert is ignored')
await as(B, `insert into public.items (id, section_id, text, sort_key, created_at) values ($1,$2,'Water','Zz',$3)`,
  [await uuid(), sG, now])
ok((await as(A, `select 1 from public.items where section_id=$1 and text='Water'`, [sG])).rows.length === 1,
  'member can add notes')
await fails(B, `update public.sections set deleted_at=now() where id=$1`, [sG], 'member cannot delete a shared section')
await fails(B, `insert into public.sections (id, space_id, name, color, sort_key, created_at)
                values ($1,$2,'Mine',-1,'c0',0) on conflict (id) do update set deleted_at = now()`,
  [sG, G], 'member cannot delete it through an upsert either')
await fails(B, `insert into public.sections (id, space_id, name, color, sort_key, created_at)
                values ($1,$2,'Extra',-1,'c0',0)`, [await uuid(), G], 'member cannot add sections to the space')
await fails(B, `select public.invite_to_space($1, 'x@example.com')`, [G], 'member cannot invite')
await fails(B, `select public.unshare_section($1)`, [sG], 'member cannot unshare')
await fails(A, `select public.leave_space($1)`, [G], 'owner cannot leave (unshares instead)')

// Leaving.
await as(B, `select public.leave_space($1)`, [G])
ok((await as(B, `select 1 from public.sections where id=$1`, [sG])).rows.length === 0, 'after leaving, the section is gone for B')
ok((await as(A, `select 1 from public.space_people() where email='b@example.com' and space_id=$1`, [G])).rows.length === 0,
  'and B is gone from the people list')
ok((await one(`select name from public.sections where id=$1`, [sG])).name === 'Garden 🌱', 'the owner keeps it')
await fails(B, `select public.leave_space($1)`, [G], 'cannot leave twice')

// Unsharing.
await as(A, `select public.share_section($1, 'b@example.com')`, [sG])
await as(A, `select public.unshare_section($1)`, [sG])
ok((await one(`select space_id from public.sections where id=$1`, [sG])).space_id === aPersonal,
  'unsharing moves the section back to the personal space')
ok(!(await one(`select 1 as x from public.spaces where id=$1`, [G])), 'and removes the shared space')
ok((await as(B, `select 1 from public.sections where id=$1`, [sG])).rows.length === 0, 'B loses access')
ok((await hook('d@example.com')).error, 'the open invite for D is gone too')
ok(Number((await one(`select rev from public.items where id=$1`, [gItem])).rev) > gRev0,
  'unsharing bumps item revs so devices pull them again')

// Owner deletes a shared section: gone for everyone.
const G2 = (await as(A, `select public.share_section($1, 'b@example.com') as s`, [sG])).rows[0].s
await as(A, `update public.sections set deleted_at = now() where id=$1`, [sG])
ok((await as(B, `select deleted_at from public.sections where id=$1`, [sG])).rows[0]?.deleted_at,
  'owner can delete a shared section; B receives the tombstone')
ok(G2, 'second share created a fresh space')

// ── Purge & horizon ──
await fails(A, `select public.purge_tombstones()`, [], 'clients cannot purge')
await db.query(`update public.items set deleted_at = now() - interval '40 days' where id=$1`, [i1])
const purgedRev = (await one(`select rev from public.items where id=$1`, [i1])).rev
await db.query(`select public.purge_tombstones()`)
ok(!(await one(`select 1 as x from public.items where id=$1`, [i1])), 'old tombstone purged')
ok(Number((await as(A, `select min_rev from public.sync_horizon`)).rows[0].min_rev) === Number(purgedRev),
  'horizon raised to the purged rev')

// ── Invite links ──
await fails(null, `select public.my_invite_link()`, [], 'anon has no invite link')
const linkA = (await as(A, `select public.my_invite_link() as c`)).rows[0].c
ok(/^[A-Za-z0-9_-]{22}$/.test(linkA), `invite code is 22 url-safe chars (got ${linkA})`)
ok((await as(A, `select public.my_invite_link() as c`)).rows[0].c === linkA, 'the link stays the same on every call')
ok((await as(B, `select public.my_invite_link() as c`)).rows[0].c !== linkA, 'each person has their own link')
await fails(A, `select * from public.invite_links`, [], 'invite_links is not readable by its owner')
await fails(null, `select * from public.invite_links`, [], 'nor by anon')
ok((await as(null, `select public.invite_link_valid($1) as v`, [linkA])).rows[0].v === true, 'anon can check a valid code')
ok((await as(null, `select public.invite_link_valid('nope-nope-nope-nope-nope') as v`)).rows[0].v === false, 'and an invalid one')

await fails(null, `select public.redeem_invite_link('nope-nope-nope-nope-nope', 'e@example.com')`, [], 'a wrong code redeems nothing')
await fails(null, `select public.redeem_invite_link($1, 'not an email')`, [linkA], 'redeem needs a real email')
ok((await hook('e@example.com')).error, 'unredeemed email still refused')
await as(null, `select public.redeem_invite_link($1, ' E@Example.com ')`, [linkA])
ok(Object.keys(await hook('e@example.com')).length === 0, 'a redeemed link admits that email')
await as(null, `select public.redeem_invite_link($1, 'f@example.com')`, [linkA])
ok(Object.keys(await hook('f@example.com')).length === 0, 'the same link works for a second person')
const viaA = await one(`select invited_by, via_link is not null as v from public.space_invites where email = 'e@example.com'`)
ok(viaA.invited_by === A && viaA.v, 'who invited whom is recorded')

const invitesBefore = Number((await one(`select count(*) as n from public.space_invites`)).n)
await as(null, `select public.redeem_invite_link($1, 'B@example.com')`, [linkA])
ok(Number((await one(`select count(*) as n from public.space_invites`)).n) === invitesBefore,
  'redeeming for an existing account changes nothing (and says nothing)')

// ── Example lists for a new account ──
const E = await createUser('e@example.com')
ok((await one(`select accepted_at from public.space_invites where email = 'e@example.com'`)).accepted_at,
  'link invite marked accepted on sign-up')
const eSections = (await as(E, `select name, emoji, sort_key, color from public.sections order by sort_key`)).rows
ok(eSections.map((r) => `${r.emoji} ${r.name} ${r.sort_key}`).join() === '🛒 Groceries a0,🏠 Household a1',
  `new account gets Groceries and Household (got ${eSections.map((r) => r.name)})`)
ok(eSections.every((r) => r.color === -1015702), 'example lists use the brand coral')
const eItems = (await as(E, `select s.name as list, i.text, i.is_checked, i.sort_key, i.due_at, i.repeat_weeks, i.created_by
                             from public.items i join public.sections s on s.id = i.section_id order by s.sort_key, i.sort_key`)).rows
ok(eItems.length === 5, `5 example notes, all explaining the app (got ${eItems.length})`)
ok(eItems.every((r) => r.created_by === E), 'example notes belong to the new account')
const byText = (t) => eItems.find((r) => r.text.startsWith(t))
ok(eItems.filter((r) => r.is_checked).map((r) => r.text).join() === 'Tap the circle to tick something off', 'one ticked example')
ok(!byText('Oat milk') && !byText('Take out the bins') && !byText('Water plants'), 'no made-up groceries or chores')
const dayMs = 86400000, tNow = Date.now()
const rep = byText('This note will reappear'), soon = byText('This note will become due')
ok(rep.repeat_weeks === 2 && Number(rep.due_at) <= tNow + 1000, 'repeat example is due now, every 2 weeks')
ok(soon.repeat_weeks === null && Math.abs(Number(soon.due_at) - (tNow + 2 * dayMs)) < 60000, 'due example is due in 2 days')
const keysOk = ['Groceries', 'Household'].every((l) => {
  const k = eItems.filter((r) => r.list === l).map((r) => r.sort_key)
  return k.join() === [...k].sort().join() && new Set(k).size === k.length
})
ok(keysOk, 'example keys are unique and in display order')
ok((await as(A, `select 1 from public.sections where space_id = (select id from public.spaces where kind = 'personal' and created_by = $1)`, [E])).rows.length === 0,
  'nobody else sees the new account\'s examples')

const linkB = (await as(B, `select public.my_invite_link() as c`)).rows[0].c
await as(null, `select public.redeem_invite_link($1, 'f@example.com')`, [linkB])
ok((await one(`select invited_by from public.space_invites where email = 'f@example.com'`)).invited_by === A,
  'another link cannot take over an open invite')
await fails(B, `select public.handle_deleted_user()`, [], 'trigger functions are not callable')
await fails(null, `select public.handle_disabled_invite_link()`, [], 'not by anon either')

// ── Switching a link off ──
await db.query(`update public.invite_links set disabled_at = now() where code = $1`, [linkA])
ok((await hook('f@example.com')).error, 'switching a link off withdraws its unused invites')
ok((await as(null, `select public.invite_link_valid($1) as v`, [linkA])).rows[0].v === false, 'a switched-off link is invalid')
await fails(null, `select public.redeem_invite_link($1, 'g@example.com')`, [linkA], 'and redeems nothing')
const linkA2 = (await as(A, `select public.my_invite_link() as c`)).rows[0].c
ok(linkA2 !== linkA && (await as(null, `select public.invite_link_valid($1) as v`, [linkA2])).rows[0].v, 'the owner gets a new link')

// ── Deleting an account ──
const sE = await uuid()
await as(E, `insert into public.sections (id, space_id, name, color, sort_key, created_at)
             values ($1, (select id from public.spaces where kind = 'personal'), 'Trip', -1, 'b0', 0)`, [sE])
const GE = (await as(E, `select public.share_section($1, 'b@example.com') as s`, [sE])).rows[0].s
await as(E, `select public.share_section($1, 'h@example.com')`, [sE])  // open invite to a stranger
const bItemInA = await uuid()
await as(E, `insert into public.items (id, section_id, text, sort_key, created_at) values ($1, $2, 'From E', 'a0', 0)`, [bItemInA, sE])
// E is a member of A's shared section too.
const sAE = await uuid()
await as(A, `insert into public.sections (id, space_id, name, color, sort_key, created_at) values ($1,$2,'Party',-1,'c1',0)`, [sAE, aPersonal])
const GAE = (await as(A, `select public.share_section($1, 'e@example.com') as s`, [sAE])).rows[0].s
const eNote = await uuid()
await as(E, `insert into public.items (id, section_id, text, sort_key, created_at) values ($1, $2, 'Cake', 'a0', 0)`, [eNote, sAE])
await as(E, `update public.items set created_by = null where id = $1`, [eNote])
ok((await one(`select created_by from public.items where id = $1`, [eNote])).created_by === E, 'a client still cannot clear authorship')

await db.query(`delete from auth.users where id = $1`, [E])
ok(!(await one(`select 1 as x from public.spaces where id = $1`, [GE])), 'a deleted account\'s shared space is gone')
ok((await as(B, `select 1 from public.sections where id = $1`, [sE])).rows.length === 0, 'for its members too')
ok(!(await one(`select 1 as x from public.spaces where created_by = $1`, [E])), 'and so is its personal space')
ok(!(await one(`select 1 as x from public.space_invites where email in ('e@example.com', 'h@example.com')`)),
  'invites to and from its lists, and its own invite row, are gone')
ok((await one(`select 1 as x from public.spaces where id = $1`, [GAE])), 'a list someone else shared with it stays')
const cake = await one(`select created_by from public.items where id = $1`, [eNote])
ok(cake && cake.created_by === null, 'notes it added there stay, without author')
ok(!(await one(`select 1 as x from public.space_members where user_id = $1`, [E])), 'its memberships are gone')
ok((await hook('e@example.com')).error, 'coming back needs a new invite')
await as(null, `select public.redeem_invite_link($1, 'e@example.com')`, [linkA2])
ok(Object.keys(await hook('e@example.com')).length === 0, 'and a link works for that again')

// ── Admin dashboard: admin_reader sees totals and masked addresses, nothing else ──
await db.query(`update auth.users set created_at = now() - interval '10 days' where id = $1`, [C])
await db.query(`insert into auth.sessions (user_id, created_at, updated_at, refreshed_at) values
  ($1, now(), now(), null),
  ($2, now() - interval '10 days', now() - interval '10 days', now() at time zone 'UTC'),
  ($3, now() - interval '10 days', now() - interval '10 days', null)`, [A, B, C])
await db.query(`insert into auth.users (email, deleted_at) values ('gone@example.com', now())`)
const overview = async () => (await asRole('admin_reader', `select admin.overview() as o`)).rows[0].o
const liveAccounts = Number((await one(`select count(*) as n from auth.users where deleted_at is null`)).n)
const o1 = await overview()
ok(Number(o1.accounts) === liveAccounts, `overview counts live accounts (got ${o1.accounts} of ${liveAccounts})`)
ok(Number(o1.new_7d) === liveAccounts - 1, 'an account older than 7 days is not new')
ok(Number(o1.active_7d) === 2, `active = recent session update or token refresh (got ${o1.active_7d})`)
ok(o1.notes_per_day.length === 30, '30 days of notes')
const todayBerlin = (await one(`select ((now() at time zone 'Europe/Berlin')::date)::text as d`)).d
ok(o1.notes_per_day[29].day === todayBerlin, `last day is today in Berlin (got ${o1.notes_per_day[29].day})`)
ok(Number(o1.db_bytes) > 0, 'database size is reported')

const tNotes = Date.now()
await as(A, `insert into public.items (id, section_id, text, sort_key, created_at) values
  ($1, $3, 'Admin 1', 'za', $4), ($2, $3, 'Admin 2', 'zb', $4)`, [await uuid(), await uuid(), sH, tNotes])
await as(A, `insert into public.items (id, section_id, text, sort_key, created_at) values ($1, $2, 'Old', 'zc', $3)`,
  [await uuid(), sH, tNotes - 3 * dayMs])
const o2 = await overview()
ok(o2.notes_per_day[29].n === o1.notes_per_day[29].n + 2, 'notes added today are counted')
ok(o2.notes_per_day[26].n === o1.notes_per_day[26].n + 1, 'and on the day they were added')
const K = await createUser('k@example.com')
const o3 = await overview()
ok(o3.notes_per_day[29].n === o2.notes_per_day[29].n, 'example notes of a new account are not counted')

const accounts = (await asRole('admin_reader', `select * from admin.accounts()`)).rows
ok(accounts.length === liveAccounts + 1, 'every live account is listed, the deleted one is not')
ok(accounts.every((r) => r.email === '—' || /^.•••@[^@]+$/.test(r.email)), 'addresses come back masked')
ok(!accounts.some((r) => /^(a|b|c|k)@/i.test(r.email)), 'no full address leaves the database')
const kRow = accounts.find((r) => r.email === 'k•••@example.com')
ok(kRow && Number(kRow.notes) === 0 && kRow.last_active === null, 'a new account has no notes of its own and no activity yet')
ok(Number(accounts.find((r) => r.email === 'A•••@example.com')?.notes) >= 3, 'notes someone added are counted')
const actives = accounts.map((r) => r.last_active).filter(Boolean).map((d) => new Date(d).getTime())
ok(actives.every((t, j) => j === 0 || actives[j - 1] >= t) && accounts[0].last_active, 'newest activity first')

await asRole('service_role', `insert into public.function_errors (fn, status, code) values ('scan-recipe', 502, 'upstream 429')`)
await roleFails('service_role', `insert into public.function_errors (fn, status, code) values ('DROP TABLE', 502, null)`,
  'function_errors only takes function names')
const errs = (await asRole('admin_reader', `select * from admin.recent_errors(5)`)).rows
ok(errs.length === 1 && errs[0].fn === 'scan-recipe' && errs[0].status === 502 && errs[0].code === 'upstream 429',
  'admin_reader sees recent errors')
ok(Number((await overview()).errors_24h) === 1, 'and their count')

for (const t of ['public.items', 'public.sections', 'public.spaces', 'public.space_invites', 'public.invite_links',
                 'public.function_errors', 'auth.users', 'auth.sessions']) {
  await roleFails('admin_reader', `select * from ${t} limit 1`, `admin_reader cannot read ${t}`)
}
await roleFails('admin_reader', `insert into public.function_errors (fn, status) values ('x', 500)`, 'admin_reader cannot write errors')
await roleFails('admin_reader', `select public.purge_tombstones()`, 'admin_reader cannot purge')
await fails(A, `select admin.overview()`, [], 'a signed-in user cannot call the admin functions')
await fails(null, `select * from admin.accounts()`, [], 'nor can anon')
await fails(A, `select * from public.function_errors`, [], 'a signed-in user cannot read function_errors')
await fails(A, `insert into public.function_errors (fn, status) values ('x', 500)`, [], 'nor write it')
await fails(null, `insert into public.function_errors (fn, status) values ('x', 500)`, [], 'nor can anon')
await db.query(`insert into auth.users (email, email_confirmed_at) values ('typo@example.com', null)`)
const oU = await overview()
ok(Number(oU.accounts) === liveAccounts + 1, `an account that never confirmed its code is not counted (got ${oU.accounts})`)
ok(!(await asRole('admin_reader', `select * from admin.accounts()`)).rows.some((r) => r.email === 't•••@example.com'),
  'nor listed')
for (const fn of ['admin.overview()', 'admin.accounts()', 'admin.recent_errors(integer)']) {
  const acl = await one(`select has_function_privilege('anon', $1, 'execute') as anon,
                                has_function_privilege('authenticated', $1, 'execute') as auth,
                                has_function_privilege('service_role', $1, 'execute') as svc,
                                has_function_privilege('admin_reader', $1, 'execute') as reader`, [fn])
  ok(!acl.anon && !acl.auth && !acl.svc && acl.reader, `only admin_reader may execute ${fn}, schema lock aside`)
}
ok(K, 'fixture account created')

console.log(`${passes} passed, ${failures} failed`)
process.exit(failures ? 1 : 0)
