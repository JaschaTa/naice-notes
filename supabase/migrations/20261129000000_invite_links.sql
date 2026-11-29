-- Invite links, example lists for new accounts, and cleanup when an account is deleted.
--
-- Invite links: every account has one personal link (naice-notes.com/invite#<code>), reusable,
-- meant for chats and group chats. The invite page redeems the code for the email the newcomer
-- types *before* asking for the sign-in code. Redeeming adds an account-only row to
-- space_invites (space_id null), so hook_before_user_created and handle_new_user gate and accept
-- exactly as they do for email invites. Who invited whom stays in space_invites (invited_by,
-- via_link); the app never shows it.
--
-- A link can be switched off by hand (update invite_links set disabled_at = now() where …); the
-- owner's next my_invite_link() call makes a new one.

create table public.invite_links (
  id           uuid primary key default gen_random_uuid(),
  owner        uuid not null references auth.users (id) on delete cascade,
  code         text not null unique check (length(code) >= 20),
  created_at   timestamptz not null default now(),
  disabled_at  timestamptz
);

create unique index invite_links_one_active on public.invite_links (owner) where disabled_at is null;

alter table public.invite_links enable row level security;  -- no policies: RPCs only
revoke all on public.invite_links from anon, authenticated;

alter table public.space_invites
  add column via_link uuid references public.invite_links (id) on delete set null;

-- The caller's active link code, made on first use. 122 random bits from a v4 uuid, url-safe.
create function public.my_invite_link()
returns text
language plpgsql security definer set search_path = ''
as $$
declare
  v_code text;
begin
  if auth.uid() is null then
    raise exception 'not signed in' using errcode = 'insufficient_privilege';
  end if;
  select code into v_code from public.invite_links where owner = auth.uid() and disabled_at is null;
  if v_code is null then
    v_code := translate(rtrim(encode(uuid_send(gen_random_uuid()), 'base64'), '='), '+/', '-_');
    insert into public.invite_links (owner, code) values (auth.uid(), v_code)
    on conflict (owner) where disabled_at is null do nothing;
    -- Two calls at once: the loser reads the winner's code.
    select code into v_code from public.invite_links where owner = auth.uid() and disabled_at is null;
  end if;
  return v_code;
end;
$$;

-- For the invite page, before anyone signs in: is this code still good?
create function public.invite_link_valid(p_code text)
returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (select 1 from public.invite_links where code = p_code and disabled_at is null);
$$;

-- Lets the holder of a valid code create an account for p_email. Says nothing about whether the
-- address already has an account: for an existing one it does nothing, and they just sign in.
create function public.redeem_invite_link(p_code text, p_email text)
returns void
language plpgsql security definer set search_path = ''
as $$
declare
  v_email text := lower(trim(p_email));
  v_link  public.invite_links;
begin
  select * into v_link from public.invite_links where code = p_code and disabled_at is null;
  if not found then
    raise exception 'invite link not valid' using errcode = 'invalid_parameter_value';
  end if;
  if v_email !~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' or length(v_email) > 254 then
    raise exception 'not an email address' using errcode = 'invalid_parameter_value';
  end if;
  if exists (select 1 from auth.users where lower(email) = v_email) then
    return;
  end if;
  -- A row can already exist. An open one (earlier redeem) stays as it is, so another link can't
  -- take it over. An accepted one belongs to a deleted account: re-open it for this link.
  insert into public.space_invites (space_id, email, invited_by, via_link)
  values (null, v_email, v_link.owner, v_link.id)
  on conflict (space_id, email) do update
    set invited_by = excluded.invited_by, via_link = excluded.via_link, accepted_at = null
    where public.space_invites.accepted_at is not null;
end;
$$;

-- Switching a link off also withdraws what it let in but wasn't used yet.
create function public.handle_disabled_invite_link()
returns trigger
language plpgsql security definer set search_path = ''
as $$
begin
  if new.disabled_at is not null and old.disabled_at is null then
    delete from public.space_invites where via_link = new.id and accepted_at is null;
  end if;
  return null;
end;
$$;

create trigger invite_links_disabled after update on public.invite_links
  for each row execute function public.handle_disabled_invite_link();

-- Unchanged account setup, plus two example lists so a newcomer doesn't start on an empty
-- screen. Keys are fractional-indexing keys (a0 < a1 < …, byte order), ascending = top.
create or replace function public.handle_new_user()
returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
  v_space     uuid;
  v_groceries uuid := gen_random_uuid();
  v_household uuid := gen_random_uuid();
  v_now       bigint := (extract(epoch from now()) * 1000)::bigint;
  v_day       bigint := 86400000;
  v_coral     integer := -1015702;  -- 0xFFF0806A as a signed ARGB int, the clients' BRAND_COLOR
begin
  insert into public.spaces (name, kind, created_by)
  values ('Personal', 'personal', new.id)
  returning id into v_space;

  insert into public.space_members (space_id, user_id, role) values (v_space, new.id, 'owner');

  insert into public.space_members (space_id, user_id, role)
  select i.space_id, new.id, 'member'
  from public.space_invites i
  where i.email = lower(new.email) and i.accepted_at is null and i.space_id is not null
  on conflict do nothing;

  update public.space_invites set accepted_at = now()
  where email = lower(new.email) and accepted_at is null;

  insert into public.sections (id, space_id, name, color, emoji, sort_key, created_at) values
    (v_groceries, v_space, 'Groceries', v_coral, '🛒', 'a0', v_now),
    (v_household, v_space, 'Household', v_coral, '🏠', 'a1', v_now);

  insert into public.items (id, section_id, text, is_checked, sort_key, created_at, created_by, due_at, repeat_weeks)
  select gen_random_uuid(), s, t, c, k, v_now, new.id, d, r
  from (values
    (v_groceries, 'Hold 🎙 and say what you need',                          false, 'a0', null::bigint, null::integer),
    (v_groceries, 'Tap 📷 on a recipe photo to add its ingredients',        false, 'a1', null, null),
    (v_groceries, 'Oat milk',                                                false, 'a2', null, null),
    (v_groceries, 'Bananas',                                                 false, 'a3', null, null),
    (v_groceries, 'Coffee beans',                                            false, 'a4', null, null),
    (v_groceries, 'Tap the circle to tick something off',                    true,  'a5', null, null),
    (v_household, 'Take out the bins',                                       false, 'a0', null, null),
    (v_household, 'Fix the dripping tap',                                    false, 'a1', null, null),
    (v_household, 'This note will reappear every 2 weeks. Press 🔁 to reset. Add repeats via 🗓️',
                                                                             false, 'a2', v_now, 2),
    (v_household, 'This note will become due in 2 days. Add a timer via 🗓️', false, 'a3', v_now + 2 * v_day, null),
    (v_household, 'Water plants',                                            false, 'a4', v_now + 4 * v_day, 1)
  ) as e(s, t, c, k, d, r);

  return new;
end;
$$;

-- Deleting an account (Edge Function delete-account) cascades everything keyed by user id:
-- spaces they created with their sections and items, memberships, their invite link. Rows that
-- only carry the email address don't, so they go here.
create function public.handle_deleted_user()
returns trigger
language plpgsql security definer set search_path = ''
as $$
begin
  delete from public.space_invites where email = lower(old.email);
  return old;
end;
$$;

create trigger on_auth_user_deleted before delete on auth.users
  for each row execute function public.handle_deleted_user();

-- items.created_by is "on delete set null", but guard_item_write put the old author back, so the
-- foreign key's own update was undone. Clients still can't touch authorship (their writes run
-- at trigger depth 1); the cascade from a deleted account runs nested and may clear it.
create or replace function public.guard_item_write()
returns trigger
language plpgsql set search_path = ''
as $$
begin
  if tg_op = 'INSERT' then
    new.created_by := coalesce(new.created_by, auth.uid());
  else
    if not (new.created_by is null and pg_trigger_depth() > 1) then
      new.created_by := old.created_by;  -- authorship is not editable
    end if;
    if new.section_id is distinct from old.section_id
       and private.section_space(new.section_id) is distinct from private.section_space(old.section_id) then
      raise exception 'items cannot move between spaces; tombstone and re-create instead'
        using errcode = 'check_violation';
    end if;
  end if;
  return new;
end;
$$;

revoke execute on function public.my_invite_link(), public.invite_link_valid(text),
                           public.redeem_invite_link(text, text), public.handle_deleted_user(),
                           public.handle_disabled_invite_link()
  from public, anon, authenticated;
grant execute on function public.my_invite_link() to authenticated;
grant execute on function public.invite_link_valid(text), public.redeem_invite_link(text, text) to anon, authenticated;
