-- Kinetism Android support: push tokens, push on new notifications, Realtime for
-- notifications, and the physiotherapist overview (development prototype, not a
-- validated medical device).
--
-- PROPOSED MIGRATION. NOT APPLIED to Kinetism-Dev (reference jyibhybrxxvkwbhzxqmk).
-- Verified on the LOCAL Supabase stack only (`supabase start`, `supabase test db`).
-- Review before applying.
--
-- Requires 20261130000001_kinetism_schema.sql and 20261201000001_patient_invites.sql.
-- Additive only: it enables pg_net, creates one table (with an updated_at trigger),
-- two functions, the push trigger on notifications and one view, and adds
-- public.notifications to the supabase_realtime publication. It never updates or
-- deletes an existing row and does not alter an existing table or policy.
--
-- Design rules
--   * device_push_tokens: one row per FCM registration token (the token is unique).
--     A signed-in user reads and changes only their own rows; anon has no access.
--     register_push_token() is the app's path: it upserts the caller's token and
--     takes over a token last registered by another login on the same phone (the
--     device now belongs to the caller).
--   * Push: after a notification row is inserted, a trigger queues an HTTP POST
--     (pg_net; sent only after the transaction commits) of that row to the
--     push-notify Edge Function, but only when both Vault secrets
--     `kinetism_push_url` and `kinetism_push_secret` exist and the recipient has a
--     registered device. Otherwise it does nothing. It never makes the insert fail.
--   * The Edge Function, not this trigger, decides the visible push text, which is
--     generic: no clinical details leave the project in a push payload.
--   * Realtime: the app subscribes to INSERTs on its own notifications; RLS
--     (recipient_id = auth.uid()) decides what each subscriber receives.
--   * physio_patient_overview runs with the caller's rights (security_invoker), so
--     the existing RLS decides the rows: a physiotherapist sees assigned patients,
--     a patient sees their own record only.

begin;

create extension if not exists pg_net with schema extensions;

-- ======================================================== device push tokens

create table public.device_push_tokens (
  id           uuid primary key default gen_random_uuid(),
  user_id      uuid not null default auth.uid()
               references public.profiles (id) on delete cascade,
  token        text not null unique check (char_length(token) between 1 and 4096),
  platform     text not null default 'android' check (platform in ('android')),
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now(),
  last_seen_at timestamptz not null default now()
);
create index device_push_tokens_user_idx on public.device_push_tokens (user_id);

create trigger device_push_tokens_touch before update on public.device_push_tokens
  for each row execute function public.touch_updated_at();

revoke all on public.device_push_tokens from public, anon, authenticated;
grant select, delete on public.device_push_tokens to authenticated;
grant insert (user_id, token, platform, last_seen_at) on public.device_push_tokens to authenticated;
grant update (token, platform, last_seen_at) on public.device_push_tokens to authenticated;
-- The push-notify Edge Function reads a recipient's tokens and removes the ones
-- FCM reports as gone. Explicit, in case new tables are not exposed by default.
grant select, delete on public.device_push_tokens to service_role;

alter table public.device_push_tokens enable row level security;

create policy push_tokens_select on public.device_push_tokens for select to authenticated
  using (user_id = (select auth.uid()));
create policy push_tokens_insert on public.device_push_tokens for insert to authenticated
  with check (user_id = (select auth.uid()));
create policy push_tokens_update on public.device_push_tokens for update to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()));
create policy push_tokens_delete on public.device_push_tokens for delete to authenticated
  using (user_id = (select auth.uid()));

-- Register (or refresh) this phone's FCM token for the signed-in user. A token
-- registered earlier by another login moves to the caller. Returns the row.
create function public.register_push_token(p_token text)
returns public.device_push_tokens
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := (select auth.uid());
  r   public.device_push_tokens;
begin
  if uid is null then
    raise exception 'sign in required' using errcode = '28000';
  end if;
  if p_token is null or char_length(p_token) not between 1 and 4096 then
    raise exception 'invalid push token' using errcode = '22023';
  end if;
  insert into public.device_push_tokens as t (user_id, token, platform)
  values (uid, p_token, 'android')
  on conflict (token) do update
     set user_id = excluded.user_id,
         last_seen_at = now()
  returning t.* into r;
  return r;
end;
$$;

revoke all on function public.register_push_token(text) from public, anon;
grant execute on function public.register_push_token(text) to authenticated;

-- ============================================================ push on insert

create function public.notifications_push()
returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
  v_url    text;
  v_secret text;
begin
  begin
    -- Nobody to reach, or push is not configured: nothing to do.
    if not exists (select 1 from public.device_push_tokens d
                    where d.user_id = new.recipient_id) then
      return null;
    end if;
    select s.decrypted_secret into v_url
      from vault.decrypted_secrets s where s.name = 'kinetism_push_url';
    select s.decrypted_secret into v_secret
      from vault.decrypted_secrets s where s.name = 'kinetism_push_secret';
    if coalesce(v_url, '') = '' or coalesce(v_secret, '') = '' then
      return null;
    end if;
    perform net.http_post(
      url := v_url,
      body := pg_catalog.to_jsonb(new),
      headers := pg_catalog.jsonb_build_object(
        'Content-Type', 'application/json',
        'x-kinetism-secret', v_secret),
      timeout_milliseconds := 10000);
  exception when others then
    -- Never block the notification itself.
    raise warning 'kinetism push for notification % not queued: % (%)',
      new.id, sqlerrm, sqlstate;
  end;
  return null;
end;
$$;

revoke all on function public.notifications_push() from public, anon, authenticated;

create trigger notifications_push after insert on public.notifications
  for each row execute function public.notifications_push();

-- ================================================================== realtime

do $$
begin
  if exists (select 1 from pg_catalog.pg_publication where pubname = 'supabase_realtime')
     and not exists (select 1 from pg_catalog.pg_publication_tables
                      where pubname = 'supabase_realtime'
                        and schemaname = 'public' and tablename = 'notifications') then
    alter publication supabase_realtime add table public.notifications;
  end if;
end
$$;

-- ==================================================== physiotherapist overview
-- One row per patient record the caller may see. Activity counts only live data
-- (simulator-labelled rows are practice, not patient activity). Grades use the
-- affected side when it is recorded. *_grade_dropped compares the two latest
-- confirmed whole grades (modifiers are shown, not compared).

create view public.physio_patient_overview
with (security_invoker = true)
as
select
  p.id                                         as patient_id,
  p.patient_code,
  p.full_name,
  p.affected_side,
  (p.user_id is not null)                      as linked,
  greatest(g.last_at, m.last_at, a.last_at)    as last_activity_at,
  g.last_7d                                    as sessions_last_7d,
  a.unconfirmed                                as unconfirmed_assessments,
  e.pending                                    as pending_plans,
  e.active_until                               as active_plan_valid_until,
  sc.grade                                     as shoulder_confirmed_grade,
  sc.modifier                                  as shoulder_confirmed_modifier,
  sc.assessed_at                               as shoulder_confirmed_assessed_at,
  sc.previous_grade                            as shoulder_previous_confirmed_grade,
  sc.previous_modifier                         as shoulder_previous_confirmed_modifier,
  coalesce(sc.grade < sc.previous_grade, false) as shoulder_grade_dropped,
  sp.provisional_grade                         as shoulder_provisional_grade,
  sp.assessed_at                               as shoulder_provisional_assessed_at,
  ec.grade                                     as elbow_confirmed_grade,
  ec.modifier                                  as elbow_confirmed_modifier,
  ec.assessed_at                               as elbow_confirmed_assessed_at,
  ec.previous_grade                            as elbow_previous_confirmed_grade,
  ec.previous_modifier                         as elbow_previous_confirmed_modifier,
  coalesce(ec.grade < ec.previous_grade, false) as elbow_grade_dropped,
  ep.provisional_grade                         as elbow_provisional_grade,
  ep.assessed_at                               as elbow_provisional_assessed_at
from public.patients p
cross join lateral (
  select max(s.recorded_at) as last_at,
         (count(*) filter (where s.recorded_at > now() - interval '7 days'))::integer as last_7d
    from public.game_sessions s
   where s.patient_id = p.id and s.data_source = 'live'
) g
cross join lateral (
  select max(mm.recorded_at) as last_at
    from public.movement_measurements mm
   where mm.patient_id = p.id and mm.data_source = 'live'
) m
cross join lateral (
  select max(x.assessed_at) as last_at,
         (count(*) filter (where x.status = 'provisional'))::integer as unconfirmed
    from public.mmt_assessments x
   where x.patient_id = p.id
) a
cross join lateral (
  select (count(*) filter (where pl.status = 'pending'))::integer as pending,
         max(pl.valid_until) filter (
           where pl.status = 'approved'
             and (pl.valid_from is null or pl.valid_from <= now())
             and (pl.valid_until is null or pl.valid_until > now())) as active_until
    from public.exercise_plans pl
   where pl.patient_id = p.id
) e
cross join lateral (
  select max(c.clinical_grade)    filter (where c.n = 1) as grade,
         max(c.clinical_modifier) filter (where c.n = 1) as modifier,
         max(c.assessed_at)       filter (where c.n = 1) as assessed_at,
         max(c.clinical_grade)    filter (where c.n = 2) as previous_grade,
         max(c.clinical_modifier) filter (where c.n = 2) as previous_modifier
    from (select x.clinical_grade, x.clinical_modifier, x.assessed_at,
                 row_number() over (order by x.assessed_at desc, x.confirmed_at desc, x.id desc) as n
            from public.mmt_assessments x
           where x.patient_id = p.id and x.movement = 'shoulder_abduction'
             and x.status = 'confirmed'
             and (p.affected_side is null or x.side = p.affected_side)) c
   where c.n <= 2
) sc
left join lateral (
  select x.provisional_grade, x.assessed_at
    from public.mmt_assessments x
   where x.patient_id = p.id and x.movement = 'shoulder_abduction'
     and x.status = 'provisional'
     and (p.affected_side is null or x.side = p.affected_side)
   order by x.assessed_at desc, x.created_at desc, x.id desc
   limit 1
) sp on true
cross join lateral (
  select max(c.clinical_grade)    filter (where c.n = 1) as grade,
         max(c.clinical_modifier) filter (where c.n = 1) as modifier,
         max(c.assessed_at)       filter (where c.n = 1) as assessed_at,
         max(c.clinical_grade)    filter (where c.n = 2) as previous_grade,
         max(c.clinical_modifier) filter (where c.n = 2) as previous_modifier
    from (select x.clinical_grade, x.clinical_modifier, x.assessed_at,
                 row_number() over (order by x.assessed_at desc, x.confirmed_at desc, x.id desc) as n
            from public.mmt_assessments x
           where x.patient_id = p.id and x.movement = 'elbow_flexion'
             and x.status = 'confirmed'
             and (p.affected_side is null or x.side = p.affected_side)) c
   where c.n <= 2
) ec
left join lateral (
  select x.provisional_grade, x.assessed_at
    from public.mmt_assessments x
   where x.patient_id = p.id and x.movement = 'elbow_flexion'
     and x.status = 'provisional'
     and (p.affected_side is null or x.side = p.affected_side)
   order by x.assessed_at desc, x.created_at desc, x.id desc
   limit 1
) ep on true;

revoke all on public.physio_patient_overview from public, anon, authenticated;
grant select on public.physio_patient_overview to authenticated;

commit;
