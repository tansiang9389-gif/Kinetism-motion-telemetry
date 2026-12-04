-- pgTAP tests for 20261205000001_android_push_and_overview.sql (synthetic users and
-- data only). Run with `supabase test db` against the LOCAL stack only, never against
-- a project holding real patients. Everything runs in one transaction that is rolled
-- back, so no push request is ever sent. The local seed may be loaded: every
-- assertion is scoped to the synthetic ids below.

begin;
select plan(66);

-- Synthetic accounts: two patient logins (e1 linked to record X, e2 linked to record Z),
-- two physiotherapists (e3 looks after X and Y, e4 looks after Z), and a login with no
-- patient record (e5).
insert into auth.users (id, email) values
  ('00000000-0000-0000-0000-0000000000e1', 'push.patient.x@example.test'),
  ('00000000-0000-0000-0000-0000000000e2', 'push.patient.z@example.test'),
  ('00000000-0000-0000-0000-0000000000e3', 'overview.physio.one@example.test'),
  ('00000000-0000-0000-0000-0000000000e4', 'overview.physio.two@example.test'),
  ('00000000-0000-0000-0000-0000000000e5', 'no.record@example.test');
update public.profiles set role = 'physiotherapist'
 where id in ('00000000-0000-0000-0000-0000000000e3', '00000000-0000-0000-0000-0000000000e4');
insert into public.patients (id, user_id, patient_code, full_name, affected_side, created_by) values
  ('30000000-0000-0000-0000-0000000000e1', '00000000-0000-0000-0000-0000000000e1',
   'OV-X', 'Overview X', 'right', '00000000-0000-0000-0000-0000000000e3'),
  ('30000000-0000-0000-0000-0000000000e2', null,
   'OV-Y', 'Overview Y', 'left', '00000000-0000-0000-0000-0000000000e3'),
  ('30000000-0000-0000-0000-0000000000e3', '00000000-0000-0000-0000-0000000000e2',
   'OV-Z', 'Overview Z', 'left', '00000000-0000-0000-0000-0000000000e4');
insert into public.physio_patient_assignments (physio_id, patient_id) values
  ('00000000-0000-0000-0000-0000000000e3', '30000000-0000-0000-0000-0000000000e1'),
  ('00000000-0000-0000-0000-0000000000e3', '30000000-0000-0000-0000-0000000000e2'),
  ('00000000-0000-0000-0000-0000000000e4', '30000000-0000-0000-0000-0000000000e3');

create or replace function pg_temp.act_as(uid uuid) returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims',
    json_build_object('sub', uid, 'role', 'authenticated')::text, true);
  perform set_config('role', 'authenticated', true);
end $$;
create or replace function pg_temp.act_as_admin() returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', '', true);
  perform set_config('role', 'postgres', true);
end $$;

-- ================================================================== structure
select has_table('public', 'device_push_tokens', 'device_push_tokens exists');
select ok((select relrowsecurity from pg_catalog.pg_class
            where oid = 'public.device_push_tokens'::regclass),
  'row level security is on for device_push_tokens');
select table_privs_are('public', 'device_push_tokens', 'anon', array[]::text[],
  'anon has no privileges on device_push_tokens');
select table_privs_are('public', 'device_push_tokens', 'authenticated',
  array['SELECT', 'DELETE'],
  'signed-in users: whole-table SELECT and DELETE only (INSERT and UPDATE are per column)');
select column_privs_are('public', 'device_push_tokens', 'user_id', 'authenticated',
  array['SELECT', 'INSERT'], 'the owner of a token row cannot be changed by UPDATE');
select function_privs_are('public', 'register_push_token', array['text'], 'anon',
  array[]::text[], 'anon cannot execute register_push_token');
select function_privs_are('public', 'register_push_token', array['text'], 'authenticated',
  array['EXECUTE'], 'signed-in users can execute register_push_token');
select is(
  (select count(*)::int from pg_catalog.pg_proc p
    join pg_catalog.pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public'
     and p.proname in ('register_push_token', 'notifications_push')
     and p.prosecdef and p.proconfig @> array['search_path=""']),
  2, 'both SECURITY DEFINER functions pin an empty search_path');
select has_trigger('public', 'notifications', 'notifications_push',
  'notifications have the push trigger');
select ok(exists (select 1 from pg_catalog.pg_extension where extname = 'pg_net'),
  'pg_net is installed');
select ok(exists (select 1 from pg_catalog.pg_publication_tables
                   where pubname = 'supabase_realtime'
                     and schemaname = 'public' and tablename = 'notifications'),
  'public.notifications is in the supabase_realtime publication');
select is((select reloptions from pg_catalog.pg_class
            where oid = 'public.physio_patient_overview'::regclass),
  array['security_invoker=true'], 'the overview runs with the caller''s rights');
select table_privs_are('public', 'physio_patient_overview', 'anon', array[]::text[],
  'anon has no privileges on the overview');
select table_privs_are('public', 'physio_patient_overview', 'authenticated', array['SELECT'],
  'signed-in users can only read the overview');

-- ============================================================== push tokens
select set_config('role', 'anon', true);
select throws_ok($$select * from public.device_push_tokens$$, '42501', null,
  'anon cannot read push tokens');
select throws_ok($$select public.register_push_token('synthetic-anon-token')$$, '42501', null,
  'anon cannot register a push token');
select pg_temp.act_as_admin();

-- A signed-in role without a user id is refused.
select set_config('request.jwt.claims', '', true);
select set_config('role', 'authenticated', true);
select throws_ok($$select public.register_push_token('synthetic-no-user')$$, '28000', null,
  'register_push_token requires a signed-in user');
select pg_temp.act_as_admin();

select pg_temp.act_as('00000000-0000-0000-0000-0000000000e1');
select lives_ok($$select public.register_push_token('synthetic-token-a')$$,
  'user A registers a token');
select is((select user_id from public.device_push_tokens where token = 'synthetic-token-a'),
  '00000000-0000-0000-0000-0000000000e1'::uuid, 'the token belongs to user A');
select is((select platform from public.device_push_tokens where token = 'synthetic-token-a'),
  'android', 'the platform defaults to android');
select is((public.register_push_token('synthetic-token-a')).id,
  (select id from public.device_push_tokens where token = 'synthetic-token-a'),
  'registering the same token again upserts the same row');
select is((select count(*)::int from public.device_push_tokens), 1,
  'user A still has exactly one token row');
select throws_ok($$select public.register_push_token('')$$, '22023', null,
  'an empty token is refused');
select lives_ok($$insert into public.device_push_tokens (token) values ('synthetic-token-a2')$$,
  'user A can also insert their own token directly');
select is((select count(*)::int from public.device_push_tokens), 2, 'user A sees both tokens');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000e2');
select is((select count(*)::int from public.device_push_tokens), 0,
  'user B sees none of user A''s tokens');
select lives_ok($$update public.device_push_tokens set token = 'synthetic-hijacked'
  where token = 'synthetic-token-a'$$, 'user B''s update matches no visible row');
select lives_ok($$delete from public.device_push_tokens where token = 'synthetic-token-a'$$,
  'user B''s delete matches no visible row');
select throws_ok($$insert into public.device_push_tokens (user_id, token)
  values ('00000000-0000-0000-0000-0000000000e1', 'synthetic-forged')$$, '42501', null,
  'user B cannot create a token row for user A');
select throws_ok($$insert into public.device_push_tokens (token) values ('synthetic-token-a')$$,
  '23505', null, 'a token registered by someone else cannot be inserted directly');
select pg_temp.act_as_admin();
select is((select user_id from public.device_push_tokens where token = 'synthetic-token-a'),
  '00000000-0000-0000-0000-0000000000e1'::uuid,
  'user A''s token is unchanged and still exists');
select is((select count(*)::int from public.device_push_tokens where token = 'synthetic-hijacked'),
  0, 'and was not renamed');

-- The phone changes hands: the token moves to the new login.
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e2');
select is((public.register_push_token('synthetic-token-a')).user_id,
  '00000000-0000-0000-0000-0000000000e2'::uuid,
  'register_push_token moves a token to the login now using the phone');
select throws_ok($$update public.device_push_tokens set user_id = '00000000-0000-0000-0000-0000000000e1'
  where token = 'synthetic-token-a'$$, '42501', null,
  'a token cannot be handed to another account by UPDATE');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e1');
select is((select count(*)::int from public.device_push_tokens where token = 'synthetic-token-a'), 0,
  'user A no longer sees the moved token');
select lives_ok($$delete from public.device_push_tokens where token = 'synthetic-token-a2'$$,
  'user A deletes their own token');
select pg_temp.act_as_admin();
select is((select count(*)::int from public.device_push_tokens
            where token in ('synthetic-token-a', 'synthetic-token-a2')), 1,
  'one row per token: the moved token remains once, the deleted one is gone');

-- ============================================================ overview fixture
-- Patient X (affected side right). Admin inserts allow back-dated synthetic history.
insert into public.exercise_plans (id, patient_id, proposed_by, rationale) values
  ('31000000-0000-0000-0000-0000000000e1', '30000000-0000-0000-0000-0000000000e1',
   '00000000-0000-0000-0000-0000000000e3', 'synthetic approved plan');
insert into public.exercise_plan_items
  (id, plan_id, exercise_key, exercise_level, assistance_mode, prescribed_reps, caregiver_required)
values ('32000000-0000-0000-0000-0000000000e1', '31000000-0000-0000-0000-0000000000e1',
        'pnf_d1', 2, 'active_assisted', 8, true);
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e3');
update public.exercise_plans set status = 'approved'
 where id = '31000000-0000-0000-0000-0000000000e1';
select pg_temp.act_as_admin();
insert into public.exercise_plans (id, patient_id, proposed_by, rationale) values
  ('31000000-0000-0000-0000-0000000000e2', '30000000-0000-0000-0000-0000000000e1',
   '00000000-0000-0000-0000-0000000000e1', 'synthetic pending plan');

insert into public.game_sessions
  (client_id, patient_id, plan_item_id, game_name, exercise_key, assistance_mode,
   reps, game_score, data_source, recorded_at)
select v.client_id, '30000000-0000-0000-0000-0000000000e1', '32000000-0000-0000-0000-0000000000e1',
       'Level 1 - PNF D1 Slice', 'pnf_d1', 'active_assisted', 8, 70, v.source, now() - v.ago
  from (values ('ov-s1', 'live', interval '1 hour'),
               ('ov-s2', 'live', interval '3 days'),
               ('ov-s3', 'live', interval '10 days'),
               ('ov-s4', 'simulator', interval '10 minutes')) v(client_id, source, ago);
insert into public.movement_measurements
  (client_id, patient_id, movement, side, peak_angle_deg, data_source, recorded_at)
values ('ov-m1', '30000000-0000-0000-0000-0000000000e1', 'shoulder_abduction', 'right', 80,
        'live', now() - interval '2 days'),
       ('ov-m2', '30000000-0000-0000-0000-0000000000e1', 'shoulder_abduction', 'right', 80,
        'simulator', now() - interval '5 minutes');
insert into public.mmt_assessments
  (client_id, patient_id, side, movement, assessed_at, provisional_grade, status,
   clinical_grade, clinical_modifier, confirmed_by, recorded_by)
values
  ('ov-a1', '30000000-0000-0000-0000-0000000000e1', 'right', 'shoulder_abduction',
   now() - interval '20 days', 3, 'confirmed', 3, null,
   '00000000-0000-0000-0000-0000000000e3', '00000000-0000-0000-0000-0000000000e3'),
  ('ov-a2', '30000000-0000-0000-0000-0000000000e1', 'right', 'shoulder_abduction',
   now() - interval '6 days', 2, 'confirmed', 2, 'minus',
   '00000000-0000-0000-0000-0000000000e3', '00000000-0000-0000-0000-0000000000e3'),
  ('ov-a3', '30000000-0000-0000-0000-0000000000e1', 'right', 'shoulder_abduction',
   now() - interval '5 hours', 3, 'provisional', null, null, null,
   '00000000-0000-0000-0000-0000000000e1'),
  -- the unaffected side never counts as the latest grade
  ('ov-a4', '30000000-0000-0000-0000-0000000000e1', 'left', 'shoulder_abduction',
   now() - interval '1 day', 5, 'confirmed', 5, null,
   '00000000-0000-0000-0000-0000000000e3', '00000000-0000-0000-0000-0000000000e3'),
  ('ov-a5', '30000000-0000-0000-0000-0000000000e1', 'right', 'elbow_flexion',
   now() - interval '20 days', 3, 'confirmed', 3, null,
   '00000000-0000-0000-0000-0000000000e3', '00000000-0000-0000-0000-0000000000e3'),
  ('ov-a6', '30000000-0000-0000-0000-0000000000e1', 'right', 'elbow_flexion',
   now() - interval '6 days', 4, 'confirmed', 4, null,
   '00000000-0000-0000-0000-0000000000e3', '00000000-0000-0000-0000-0000000000e3'),
  ('ov-a7', '30000000-0000-0000-0000-0000000000e1', 'left', 'elbow_flexion',
   now() - interval '3 days', 1, 'provisional', null, null, null,
   '00000000-0000-0000-0000-0000000000e1');

-- ======================================================== overview visibility
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e3');
select set_eq($$select patient_code from public.physio_patient_overview$$,
  array['OV-X', 'OV-Y'], 'a physiotherapist sees exactly their assigned patients');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e4');
select set_eq($$select patient_code from public.physio_patient_overview$$,
  array['OV-Z'], 'another physiotherapist sees only their own patient');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e1');
select set_eq($$select patient_code from public.physio_patient_overview$$,
  array['OV-X'], 'a patient sees only their own row');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e5');
select is_empty($$select * from public.physio_patient_overview$$,
  'a login without a patient record sees nothing');
select set_config('role', 'anon', true);
select throws_ok($$select * from public.physio_patient_overview$$, '42501', null,
  'anon cannot read the overview');
select pg_temp.act_as_admin();

-- ====================================================== overview computed columns
-- Read once as physiotherapist one (their RLS view of the data), check as admin.
create temp table ov_x as select * from public.physio_patient_overview with no data;
create temp table ov_y as select * from public.physio_patient_overview with no data;
grant all on ov_x, ov_y to authenticated;
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e3');
insert into ov_x select * from public.physio_patient_overview where patient_code = 'OV-X';
insert into ov_y select * from public.physio_patient_overview where patient_code = 'OV-Y';
select pg_temp.act_as_admin();

select is((select linked from ov_x), true, 'X is linked to a login');
select is((select last_activity_at from ov_x), now() - interval '1 hour',
  'last activity is the newest live session, assessment or measurement (simulator ignored)');
select is((select sessions_last_7d from ov_x), 2,
  'sessions_last_7d counts the live sessions of the last 7 days');
select is((select unconfirmed_assessments from ov_x), 2,
  'unconfirmed_assessments counts provisional assessments on any side');
select is((select pending_plans from ov_x), 1, 'one pending plan');
select is((select active_plan_valid_until from ov_x),
  (select valid_until from public.exercise_plans where id = '31000000-0000-0000-0000-0000000000e1'),
  'active_plan_valid_until is the valid_until of the current approved plan');
select is((select (shoulder_confirmed_grade, shoulder_confirmed_modifier,
                   shoulder_previous_confirmed_grade)::text from ov_x),
  '(2,minus,3)', 'shoulder: latest confirmed 2-, previous confirmed 3 (affected side only)');
select is((select shoulder_grade_dropped from ov_x), true, 'shoulder grade dropped');
select is((select shoulder_confirmed_assessed_at from ov_x), now() - interval '6 days',
  'with the date of the latest confirmed assessment');
select is((select (shoulder_provisional_grade, shoulder_provisional_assessed_at)::text from ov_x),
  (select (3::smallint, now() - interval '5 hours')::text),
  'latest provisional shoulder grade and when it was measured');
select is((select (elbow_confirmed_grade, elbow_previous_confirmed_grade)::text from ov_x),
  '(4,3)', 'elbow: latest confirmed 4, previous confirmed 3');
select is((select elbow_grade_dropped from ov_x), false, 'elbow grade did not drop');
select is((select elbow_provisional_grade from ov_x), null::smallint,
  'a provisional grade on the unaffected side is not shown');

select is((select (linked, sessions_last_7d, unconfirmed_assessments, pending_plans)::text
             from ov_y), '(f,0,0,0)', 'Y: unlinked, no sessions, nothing to confirm or review');
select ok((select last_activity_at is null and active_plan_valid_until is null
                  and shoulder_confirmed_grade is null and elbow_confirmed_grade is null
                  and shoulder_provisional_grade is null and not shoulder_grade_dropped
                  and not elbow_grade_dropped
             from ov_y), 'Y: no activity, no plan, no grades, no drop flags');

-- ================================================================ push trigger
-- Start from no push configuration, whatever this local database holds.
delete from vault.secrets where name in ('kinetism_push_url', 'kinetism_push_secret');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e1');
select lives_ok($$select public.register_push_token('synthetic-token-x')$$,
  'patient X registers a device');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000e3');
select lives_ok($$insert into public.notifications (id, recipient_id, patient_id, type, body)
  values ('33000000-0000-0000-0000-0000000000e1', '00000000-0000-0000-0000-0000000000e1',
          '30000000-0000-0000-0000-0000000000e1', 'reminder', 'synthetic reminder')$$,
  'without Vault secrets a notification insert still succeeds');
select pg_temp.act_as_admin();
select is((select count(*)::int from net.http_request_queue
            where convert_from(body, 'UTF8')::jsonb ->> 'id' = '33000000-0000-0000-0000-0000000000e1'),
  0, 'and no push request is queued');

select vault.create_secret('http://push.invalid/functions/v1/push-notify', 'kinetism_push_url');
select vault.create_secret('synthetic-push-secret', 'kinetism_push_secret');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e3');
select lives_ok($$insert into public.notifications (id, recipient_id, patient_id, type, body)
  values ('33000000-0000-0000-0000-0000000000e2', '00000000-0000-0000-0000-0000000000e1',
          '30000000-0000-0000-0000-0000000000e1', 'reminder', 'synthetic reminder')$$,
  'with both Vault secrets the insert succeeds');
select pg_temp.act_as_admin();
select is((select count(*)::int from net.http_request_queue
            where convert_from(body, 'UTF8')::jsonb ->> 'id' = '33000000-0000-0000-0000-0000000000e2'),
  1, 'and exactly one push request is queued (sent only if the transaction commits)');
select is((select (method::text, url, headers ->> 'x-kinetism-secret',
                   convert_from(body, 'UTF8')::jsonb ->> 'recipient_id',
                   convert_from(body, 'UTF8')::jsonb ->> 'type')::text
             from net.http_request_queue
            where convert_from(body, 'UTF8')::jsonb ->> 'id' = '33000000-0000-0000-0000-0000000000e2'),
  '(POST,http://push.invalid/functions/v1/push-notify,synthetic-push-secret,00000000-0000-0000-0000-0000000000e1,reminder)',
  'POST to the configured URL with the shared secret header and the notification row as body');

insert into public.notifications (id, recipient_id, type)
values ('33000000-0000-0000-0000-0000000000e3', '00000000-0000-0000-0000-0000000000e5', 'message');
select is((select count(*)::int from net.http_request_queue
            where convert_from(body, 'UTF8')::jsonb ->> 'id' = '33000000-0000-0000-0000-0000000000e3'),
  0, 'a recipient without a registered device gets no push request');

-- A broken configuration (here: an invalid URL) never blocks the notification.
select vault.update_secret(id, 'not a url') from vault.secrets where name = 'kinetism_push_url';
select set_config('client_min_messages', 'error', true);
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e3');
select lives_ok($$insert into public.notifications (id, recipient_id, patient_id, type, body)
  values ('33000000-0000-0000-0000-0000000000e4', '00000000-0000-0000-0000-0000000000e1',
          '30000000-0000-0000-0000-0000000000e1', 'reminder', 'synthetic reminder')$$,
  'a failing push request does not make the insert fail');
select pg_temp.act_as_admin();
select set_config('client_min_messages', 'notice', true);
select is((select count(*)::int from public.notifications
            where id = '33000000-0000-0000-0000-0000000000e4'), 1,
  'the notification is stored');

select * from finish();
rollback;
