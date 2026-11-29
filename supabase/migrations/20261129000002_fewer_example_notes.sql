-- Example lists for new accounts: only the notes that explain the app, no made-up groceries or
-- chores to delete first. Otherwise the same account setup as 20261129000000_invite_links.sql.
-- Accounts made before this keep what they got; nothing here touches existing rows.
--
-- Keys are fractional-indexing keys (a0 < a1 < …, byte order), ascending = top.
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
    (v_groceries, 'Hold 🎙 and say what you need',                           false, 'a0', null::bigint, null::integer),
    (v_groceries, 'Tap 📷 on a recipe photo to add its ingredients',         false, 'a1', null, null),
    (v_groceries, 'Tap the circle to tick something off',                     true,  'a2', null, null),
    (v_household, 'This note will reappear every 2 weeks. Press 🔁 to reset. Add repeats via 🗓️',
                                                                              false, 'a0', v_now, 2),
    (v_household, 'This note will become due in 2 days. Add a timer via 🗓️',  false, 'a1', v_now + 2 * v_day, null)
  ) as e(s, t, c, k, d, r);

  return new;
end;
$$;
