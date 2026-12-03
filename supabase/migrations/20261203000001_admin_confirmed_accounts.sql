-- Admin dashboard: count only confirmed accounts. Supabase creates the auth user as soon as someone
-- asks for a sign-in code, so a mistyped address or a code never entered left an "account" nobody
-- ever used (see 20261203000000_admin_reader.sql for everything else about these functions).
-- Privileges carry over: create or replace keeps the grants to admin_reader.

create or replace function admin.overview()
returns json
language sql stable security definer set search_path = ''
as $$
  with activity as (
    select s.user_id, greatest(s.created_at, s.updated_at, s.refreshed_at at time zone 'UTC') as at
    from auth.sessions s
    union all
    select u.id, u.last_sign_in_at from auth.users u where u.last_sign_in_at is not null
  ),
  confirmed as (
    select u.id, u.created_at from auth.users u where u.deleted_at is null and u.email_confirmed_at is not null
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
    'accounts',      (select count(*) from confirmed),
    'new_7d',        (select count(*) from confirmed c where c.created_at > now() - interval '7 days'),
    'active_7d',     (select count(distinct a.user_id) from activity a join confirmed c on c.id = a.user_id
                      where a.at > now() - interval '7 days'),
    'notes_per_day', (select json_agg(json_build_object('day', d.day, 'n', (select count(*) from added a where a.day = d.day))
                                      order by d.day) from days d),
    'db_bytes',      pg_database_size(current_database()),
    'errors_7d',     (select count(*) from public.function_errors e where e.at > now() - interval '7 days'),
    'errors_24h',    (select count(*) from public.function_errors e where e.at > now() - interval '24 hours')
  );
$$;

create or replace function admin.accounts()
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
  where u.deleted_at is null and u.email_confirmed_at is not null
  order by 3 desc nulls last, 2 desc;
$$;
