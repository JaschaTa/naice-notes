-- Admin dashboard (the site Worker's /admin page): a login that can only call the read functions
-- below, and a small table the Edge Functions record their failures in.
--
-- admin_reader is what the Worker connects as, behind Cloudflare Access and its own check of
-- Access's token. It has no rights on any table. It can only execute admin.overview(),
-- admin.accounts() and admin.recent_errors(), which return totals, per-day counts and masked email
-- addresses. So even a leaked password can't read a note, a list name or a full address.
-- The password is not in this file (the repo is public): set it once by hand, see supabase/README.md.
-- Until then the role can't log in.

do $$
begin
  if not exists (select 1 from pg_roles where rolname = 'admin_reader') then
    create role admin_reader login noinherit;
  end if;
end;
$$;
alter role admin_reader set statement_timeout = '5s';
alter role admin_reader connection limit 3;

-- Not in config.toml's api.schemas, so PostgREST and GraphQL never expose it.
create schema admin;
revoke all on schema admin from public;
grant usage on schema admin to admin_reader;
-- A function added here later isn't executable by everyone until granted.
alter default privileges in schema admin revoke execute on functions from public;

-- ─── Failures of the Edge Functions ─────────────────────────────────────────────────────
-- Which function, the HTTP status it answered and a short code. Never a message, a user id or the
-- request: upstream messages can echo user data. Written with the service role (functions/_shared/
-- log-error.ts), read only through admin.recent_errors(). Rows older than 30 days are purged nightly.

create table public.function_errors (
  id      bigint generated always as identity primary key,
  at      timestamptz not null default now(),
  fn      text not null check (fn ~ '^[a-z][a-z-]{0,39}$'),
  status  integer not null check (status between 100 and 599),
  code    text check (length(code) <= 80)
);
create index function_errors_at on public.function_errors (at);

alter table public.function_errors enable row level security;  -- no policies: service role only
revoke all on public.function_errors from anon, authenticated;
grant insert on public.function_errors to service_role;

-- ─── Read functions ─────────────────────────────────────────────────────────────────────
-- Activity is the latest of a session's creation, update and token refresh, or the last sign-in.
-- The apps refresh their token about hourly while open, so "active" means "had the app open".
-- refreshed_at is a timestamp without time zone, in UTC.
--
-- Example notes every account gets at sign-up have exactly their list's created_at (handle_new_user
-- stamps both with one value); notes people add never do. That is how they're left out of counts.

create function admin.overview()
returns json
language sql stable security definer set search_path = ''
as $$
  with activity as (
    select s.user_id, greatest(s.created_at, s.updated_at, s.refreshed_at at time zone 'UTC') as at
    from auth.sessions s
    union all
    select u.id, u.last_sign_in_at from auth.users u where u.last_sign_in_at is not null
  ),
  today as (select (now() at time zone 'Europe/Berlin')::date as d),
  added as (
    select (to_timestamp(i.created_at / 1000.0) at time zone 'Europe/Berlin')::date as day
    from public.items i
    join public.sections s on s.id = i.section_id
    where i.created_at <> s.created_at
      and i.created_at >= extract(epoch from ((select d from today) - 29)::timestamp at time zone 'Europe/Berlin') * 1000
  ),
  days as (
    select ((select d from today) - g)::date as day from generate_series(0, 29) g
  )
  select json_build_object(
    'accounts',      (select count(*) from auth.users u where u.deleted_at is null),
    'new_7d',        (select count(*) from auth.users u where u.deleted_at is null and u.created_at > now() - interval '7 days'),
    'active_7d',     (select count(distinct a.user_id) from activity a where a.at > now() - interval '7 days'),
    'notes_per_day', (select json_agg(json_build_object('day', d.day, 'n', (select count(*) from added a where a.day = d.day))
                                      order by d.day) from days d),
    'db_bytes',      pg_database_size(current_database()),
    'errors_7d',     (select count(*) from public.function_errors e where e.at > now() - interval '7 days'),
    'errors_24h',    (select count(*) from public.function_errors e where e.at > now() - interval '24 hours')
  );
$$;

-- Newest activity first. The address is masked here, so the full one never leaves the database.
create function admin.accounts()
returns table (email text, joined timestamptz, last_active timestamptz, notes bigint)
language sql stable security definer set search_path = ''
as $$
  select case when u.email like '%@%' then left(u.email, 1) || '•••@' || split_part(u.email, '@', 2) else '—' end,
         u.created_at,
         (select max(a.at) from (
            select greatest(s.created_at, s.updated_at, s.refreshed_at at time zone 'UTC') as at
            from auth.sessions s where s.user_id = u.id
            union all
            select u.last_sign_in_at) a),
         (select count(*) from public.items i join public.sections s on s.id = i.section_id
          where i.created_by = u.id and i.created_at <> s.created_at)
  from auth.users u
  where u.deleted_at is null
  order by 3 desc nulls last, 2 desc;
$$;

create function admin.recent_errors(p_limit integer default 10)
returns table (at timestamptz, fn text, status integer, code text)
language sql stable security definer set search_path = ''
as $$
  select e.at, e.fn, e.status, e.code
  from public.function_errors e
  order by e.at desc
  limit least(greatest(coalesce(p_limit, 10), 1), 50);
$$;

revoke all on function admin.overview(), admin.accounts(), admin.recent_errors(integer) from public, anon, authenticated;
grant execute on function admin.overview(), admin.accounts(), admin.recent_errors(integer) to admin_reader;

-- ─── Retention ──────────────────────────────────────────────────────────────────────────
-- PGlite (supabase/test) has no pg_cron, so the block skips there.
do $$
begin
  if not exists (select 1 from pg_available_extensions where name = 'pg_cron') then
    raise notice 'pg_cron not available, function_errors purge not scheduled';
    return;
  end if;
  create extension if not exists pg_cron with schema pg_catalog;
  perform cron.schedule('purge-function-errors', '23 3 * * *',
    $job$delete from public.function_errors where at < now() - interval '30 days'$job$);
end;
$$;
