-- Kinetism LOCAL demo seed. SYNTHETIC DATA ONLY: no real person, no real patient.
--
-- The Supabase CLI runs this file on the LOCAL stack only: on the first
-- `supabase start` of a fresh database and on every `supabase db reset`.
-- Never run it against Kinetism-Dev or any hosted project (and never use
-- `supabase db push --include-seed`).
--
-- Demo logins, LOCAL ONLY. The password is public: never reuse it anywhere.
--   physio@kinetism.local    physiotherapist                      kinetism-local-demo
--   patient@kinetism.local   patient, linked to Demo Patient A    kinetism-local-demo
-- Records: Demo Patient A (SYN-A, affected side right, linked) and Demo Patient B
-- (SYN-B, no login yet). The physiotherapist is assigned to both.
--
-- Patient A gets three weeks of history that goes through the real rules: each step
-- runs as the acting user (role authenticated with that user's JWT claims), so RLS
-- policies and triggers apply exactly as they do for the apps. The login is linked
-- with the invitation flow; assessments are recorded provisional by the patient and
-- confirmed by the physiotherapist; the plan is proposed (pending) by the patient
-- and approved by the physiotherapist; game sessions reference the approved items.
-- Server-set times (confirmed_at, decided_at, trigger notifications) are the seed time.

begin;

create function pg_temp.seed_act_as(uid uuid) returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims',
    json_build_object('sub', uid, 'role', 'authenticated')::text, true);
  perform set_config('role', 'authenticated', true);
end $$;
create function pg_temp.seed_act_as_admin() returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', '', true);
  perform set_config('role', 'postgres', true);
end $$;
-- A fixed time on a day N days ago (UTC; 01:30 UTC is 09:30 in Malaysia).
create function pg_temp.seed_day(days_ago int, at_time time) returns timestamptz
language sql stable as $$ select ((current_date - days_ago) + at_time) at time zone 'UTC' $$;

-- ======================================================== logins (admin step)
insert into auth.users
  (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at,
   raw_app_meta_data, raw_user_meta_data, created_at, updated_at,
   confirmation_token, recovery_token, email_change_token_new, email_change)
values
  ('00000000-0000-0000-0000-000000000000', '5eed0000-0000-4000-8000-000000000001',
   'authenticated', 'authenticated', 'physio@kinetism.local',
   extensions.crypt('kinetism-local-demo', extensions.gen_salt('bf')), now() - interval '30 days',
   '{"provider": "email", "providers": ["email"]}', '{"full_name": "Demo Physio"}',
   now() - interval '30 days', now() - interval '30 days', '', '', '', ''),
  ('00000000-0000-0000-0000-000000000000', '5eed0000-0000-4000-8000-000000000002',
   'authenticated', 'authenticated', 'patient@kinetism.local',
   extensions.crypt('kinetism-local-demo', extensions.gen_salt('bf')), now() - interval '22 days',
   '{"provider": "email", "providers": ["email"]}', '{"full_name": "Demo Patient A"}',
   now() - interval '22 days', now() - interval '22 days', '', '', '', '');

insert into auth.identities
  (user_id, provider_id, identity_data, provider, created_at, updated_at)
select u.id, u.id::text,
       jsonb_build_object('sub', u.id::text, 'email', u.email,
                          'email_verified', true, 'phone_verified', false),
       'email', u.created_at, u.created_at
  from auth.users u
 where u.id in ('5eed0000-0000-4000-8000-000000000001', '5eed0000-0000-4000-8000-000000000002');

-- Every login starts as a patient (trigger); only an admin makes a physiotherapist.
update public.profiles set role = 'physiotherapist'
 where id = '5eed0000-0000-4000-8000-000000000001';

-- ==================================== records and link (physio, then patient)
select pg_temp.seed_act_as('5eed0000-0000-4000-8000-000000000001');
-- The physiotherapist registers both records; a trigger assigns them to themselves.
insert into public.patients (id, patient_code, full_name, affected_side, created_by, created_at)
values
  ('5eed0000-0000-4000-8000-00000000000a', 'SYN-A', 'Demo Patient A', 'right',
   '5eed0000-0000-4000-8000-000000000001', now() - interval '22 days'),
  ('5eed0000-0000-4000-8000-00000000000b', 'SYN-B', 'Demo Patient B', 'left',
   '5eed0000-0000-4000-8000-000000000001', now() - interval '10 days');

select pg_temp.seed_act_as_admin();
create temp table seed_invite (token text) on commit drop;
grant all on seed_invite to authenticated;

select pg_temp.seed_act_as('5eed0000-0000-4000-8000-000000000001');
insert into seed_invite
select public.create_patient_invite('5eed0000-0000-4000-8000-00000000000a') ->> 'token';

select pg_temp.seed_act_as('5eed0000-0000-4000-8000-000000000002');
do $$
begin
  if (public.claim_patient_invite((select token from seed_invite)) ->> 'status') is distinct from 'ok' then
    raise exception 'seed: the demo patient login could not claim its invitation';
  end if;
end $$;

-- ================================================= week 0: first assessment (patient)
insert into public.mmt_assessments
  (id, client_id, patient_id, side, movement, assessed_at, test_position,
   provisional_grade, grading_method, grading_version)
values
  ('5eed0000-0000-4000-8000-0000000000e1', 'seed-a-mmt-01', '5eed0000-0000-4000-8000-00000000000a',
   'right', 'shoulder_abduction', pg_temp.seed_day(21, '01:30'), 'gravity_minimized', 2,
   'rule_based', 'rule-v1'),
  ('5eed0000-0000-4000-8000-0000000000e2', 'seed-a-mmt-02', '5eed0000-0000-4000-8000-00000000000a',
   'right', 'elbow_flexion', pg_temp.seed_day(21, '01:35'), 'against_gravity', 3,
   'rule_based', 'rule-v1');
insert into public.movement_measurements
  (client_id, patient_id, assessment_id, movement, side, peak_angle_deg, rom_deg,
   duration_s, sensor_quality, data_source, test_position, recorded_at)
values
  ('seed-a-meas-01', '5eed0000-0000-4000-8000-00000000000a', '5eed0000-0000-4000-8000-0000000000e1',
   'shoulder_abduction', 'right', 72.0, 70.5, 6.2, 'good', 'live', 'gravity_minimized',
   pg_temp.seed_day(21, '01:30')),
  ('seed-a-meas-02', '5eed0000-0000-4000-8000-00000000000a', '5eed0000-0000-4000-8000-0000000000e2',
   'elbow_flexion', 'right', 118.0, 112.0, 5.1, 'good', 'live', 'against_gravity',
   pg_temp.seed_day(21, '01:35'));

-- The patient app proposes the rule-based level 2 plan (desktop grading.rs suggest_items(2)).
insert into public.exercise_plans (id, patient_id, rationale, created_at)
values ('5eed0000-0000-4000-8000-0000000000c1', '5eed0000-0000-4000-8000-00000000000a',
        'Rule-based suggestion for exercise level 2 from the provisional shoulder grade 2 '
        || '(not clinically validated). Synthetic demo data.',
        pg_temp.seed_day(21, '02:00'));
insert into public.exercise_plan_items
  (id, plan_id, exercise_key, exercise_level, assistance_mode, prescribed_reps,
   caregiver_required, caregiver_instructions)
values
  ('5eed0000-0000-4000-8000-0000000000d1', '5eed0000-0000-4000-8000-0000000000c1',
   'pnf_d1', 2, 'active_assisted', 8, true,
   'The caregiver supports the arm and lets the patient do as much as they can. Stop if the patient reports pain.'),
  ('5eed0000-0000-4000-8000-0000000000d2', '5eed0000-0000-4000-8000-0000000000c1',
   'pnf_d2', 2, 'active_assisted', 8, true,
   'The caregiver supports the arm and lets the patient do as much as they can. Stop if the patient reports pain.'),
  ('5eed0000-0000-4000-8000-0000000000d3', '5eed0000-0000-4000-8000-0000000000c1',
   'tabletop_slide', 2, 'active_assisted', 8, true,
   'The arm rests on a table. The caregiver helps the hand slide only as much as needed. Stop if the patient reports pain.'),
  ('5eed0000-0000-4000-8000-0000000000d4', '5eed0000-0000-4000-8000-0000000000c1',
   'supine_lift', 2, 'active_assisted', 8, true,
   'The patient lies on their back. The caregiver supports the arm and lets the patient lift as much as they can. Stop if the patient reports pain.');

-- ======================================= physio confirms and approves (valid from day -20)
select pg_temp.seed_act_as('5eed0000-0000-4000-8000-000000000001');
update public.mmt_assessments
   set status = 'confirmed', clinical_grade = provisional_grade,
       clinician_notes = 'Synthetic demo confirmation.'
 where id in ('5eed0000-0000-4000-8000-0000000000e1', '5eed0000-0000-4000-8000-0000000000e2');
update public.exercise_plans
   set status = 'approved', valid_from = pg_temp.seed_day(20, '08:00'),
       decision_notes = 'Approved as suggested. Synthetic demo data.'
 where id = '5eed0000-0000-4000-8000-0000000000c1';

-- ================================================ three weeks of practice (patient)
select pg_temp.seed_act_as('5eed0000-0000-4000-8000-000000000002');
-- One round a day (two every other day) against the approved items, with rest days.
-- Scores trend from 55 to 90.
insert into public.game_sessions
  (client_id, patient_id, plan_item_id, game_name, exercise_key, assistance_mode,
   reps, clean_reps, duration_s, max_angle_deg, rom_deg, spatial_score, game_score,
   results, data_source, recorded_at)
select format('seed-a-game-%s-%s', lpad(r.d::text, 2, '0'), r.s),
       '5eed0000-0000-4000-8000-00000000000a', i.id, i.game_name, i.exercise_key,
       'active_assisted', 8,
       least(8, 4 + (20 - r.d) / 5 + (r.s - 1)),
       95 + (r.d * 13 + r.s * 7) % 60,
       70 + (20 - r.d) * 2 + (r.d % 3) * 2,
       65 + (20 - r.d) * 2 + (r.d % 3) * 2,
       least(100, greatest(0, r.score - 3 + (r.d + r.s) % 5)),
       r.score,
       jsonb_build_object(
         'side', 'right', 'level_index', i.level_index, 'points', (r.score * 10)::int,
         'stars', case when r.score >= 80 then 3 when r.score >= 65 then 2 else 1 end,
         'bombs_hit', (r.d + r.s) % 3, 'max_combo', 3 + (20 - r.d) / 3,
         'completion_percent', least(100, 70 + (20 - r.d) * 1.5), 'synthetic', true),
       'live',
       pg_temp.seed_day(r.d, '10:00') + make_interval(mins => (r.s - 1) * 25)
  from (select d, s,
               round(least(90, greatest(55, 55 + (20 - d) * 1.7 + (d * 7 + s * 3) % 6 - 2)), 1) as score
          from generate_series(1, 20) d, generate_series(1, 2) s
         where d not in (17, 12, 9, 3)
           and (s = 1 or d % 2 = 0)) r
  join (values (0, '5eed0000-0000-4000-8000-0000000000d1'::uuid, 'pnf_d1', 'Level 1 - PNF D1 Slice', 1),
               (1, '5eed0000-0000-4000-8000-0000000000d2'::uuid, 'pnf_d2', 'Level 2 - PNF D2 Slice', 2),
               (2, '5eed0000-0000-4000-8000-0000000000d3'::uuid, 'tabletop_slide', 'Level 2 - Tabletop Sliding', 3),
               (3, '5eed0000-0000-4000-8000-0000000000d4'::uuid, 'supine_lift', 'Level 2 - Supine Lift', 4))
       as i(k, id, exercise_key, game_name, level_index)
    on i.k = (r.d + r.s) % 4;

-- Weekly reassessments: the shoulder improves from grade 2 to 3.
insert into public.mmt_assessments
  (id, client_id, patient_id, side, movement, assessed_at, test_position,
   provisional_grade, grading_method, grading_version)
values
  ('5eed0000-0000-4000-8000-0000000000e3', 'seed-a-mmt-03', '5eed0000-0000-4000-8000-00000000000a',
   'right', 'shoulder_abduction', pg_temp.seed_day(14, '01:30'), 'gravity_minimized', 2,
   'rule_based', 'rule-v1'),
  ('5eed0000-0000-4000-8000-0000000000e4', 'seed-a-mmt-04', '5eed0000-0000-4000-8000-00000000000a',
   'right', 'shoulder_abduction', pg_temp.seed_day(7, '01:30'), 'against_gravity', 3,
   'rule_based', 'rule-v1'),
  ('5eed0000-0000-4000-8000-0000000000e5', 'seed-a-mmt-05', '5eed0000-0000-4000-8000-00000000000a',
   'right', 'elbow_flexion', pg_temp.seed_day(7, '01:35'), 'against_gravity', 3,
   'rule_based', 'rule-v1'),
  ('5eed0000-0000-4000-8000-0000000000e6', 'seed-a-mmt-06', '5eed0000-0000-4000-8000-00000000000a',
   'right', 'shoulder_abduction', pg_temp.seed_day(1, '01:30'), 'against_gravity', 3,
   'rule_based', 'rule-v1'),
  ('5eed0000-0000-4000-8000-0000000000e7', 'seed-a-mmt-07', '5eed0000-0000-4000-8000-00000000000a',
   'right', 'elbow_flexion', pg_temp.seed_day(1, '01:35'), 'against_gravity', 3,
   'rule_based', 'rule-v1');
insert into public.movement_measurements
  (client_id, patient_id, assessment_id, movement, side, peak_angle_deg, rom_deg,
   duration_s, sensor_quality, data_source, test_position, recorded_at)
values
  ('seed-a-meas-03', '5eed0000-0000-4000-8000-00000000000a', '5eed0000-0000-4000-8000-0000000000e3',
   'shoulder_abduction', 'right', 84.0, 82.0, 6.0, 'good', 'live', 'gravity_minimized',
   pg_temp.seed_day(14, '01:30')),
  ('seed-a-meas-04', '5eed0000-0000-4000-8000-00000000000a', '5eed0000-0000-4000-8000-0000000000e4',
   'shoulder_abduction', 'right', 104.0, 101.5, 5.8, 'good', 'live', 'against_gravity',
   pg_temp.seed_day(7, '01:30')),
  ('seed-a-meas-05', '5eed0000-0000-4000-8000-00000000000a', '5eed0000-0000-4000-8000-0000000000e5',
   'elbow_flexion', 'right', 124.0, 119.0, 4.9, 'good', 'live', 'against_gravity',
   pg_temp.seed_day(7, '01:35')),
  ('seed-a-meas-06', '5eed0000-0000-4000-8000-00000000000a', '5eed0000-0000-4000-8000-0000000000e6',
   'shoulder_abduction', 'right', 112.0, 109.0, 5.5, 'good', 'live', 'against_gravity',
   pg_temp.seed_day(1, '01:30')),
  ('seed-a-meas-07', '5eed0000-0000-4000-8000-00000000000a', '5eed0000-0000-4000-8000-0000000000e7',
   'elbow_flexion', 'right', 128.0, 123.5, 4.7, 'good', 'live', 'against_gravity',
   pg_temp.seed_day(1, '01:35')),
  -- range-of-motion checks between assessments
  ('seed-a-meas-08', '5eed0000-0000-4000-8000-00000000000a', null,
   'shoulder_abduction', 'right', 78.0, 76.0, 6.4, 'good', 'live', 'unspecified',
   pg_temp.seed_day(18, '11:00')),
  ('seed-a-meas-09', '5eed0000-0000-4000-8000-00000000000a', null,
   'shoulder_abduction', 'right', 95.0, 92.5, 6.1, 'degraded', 'live', 'unspecified',
   pg_temp.seed_day(11, '11:00')),
  ('seed-a-meas-10', '5eed0000-0000-4000-8000-00000000000a', null,
   'shoulder_abduction', 'right', 108.0, 105.0, 5.9, 'good', 'live', 'unspecified',
   pg_temp.seed_day(4, '11:00'));

-- ===================================== physio confirms weeks 1 and 2 (day -1 stays open)
select pg_temp.seed_act_as('5eed0000-0000-4000-8000-000000000001');
update public.mmt_assessments
   set status = 'confirmed', clinical_grade = 2, clinical_modifier = 'plus',
       clinician_notes = 'Synthetic demo confirmation.'
 where id = '5eed0000-0000-4000-8000-0000000000e3';
update public.mmt_assessments
   set status = 'confirmed', clinical_grade = provisional_grade,
       clinician_notes = 'Synthetic demo confirmation.'
 where id in ('5eed0000-0000-4000-8000-0000000000e4', '5eed0000-0000-4000-8000-0000000000e5');

-- ====================================================== reminders and messages
insert into public.notifications (recipient_id, patient_id, type, body, created_at)
values ('5eed0000-0000-4000-8000-000000000002', '5eed0000-0000-4000-8000-00000000000a',
        'reminder', 'Remember your exercises today.', pg_temp.seed_day(2, '01:00'));
insert into public.messages (client_id, patient_id, recipient_id, body, created_at)
values ('seed-a-msg-01', '5eed0000-0000-4000-8000-00000000000a',
        '5eed0000-0000-4000-8000-000000000002',
        'Good progress this week. Keep going with the tabletop slides. (synthetic)',
        now() - interval '3 hours');
-- The physiotherapist has seen the plan request.
update public.notifications set read_at = now()
 where recipient_id = '5eed0000-0000-4000-8000-000000000001' and type = 'plan_pending';

select pg_temp.seed_act_as('5eed0000-0000-4000-8000-000000000002');
insert into public.messages (client_id, patient_id, recipient_id, body, created_at)
values ('seed-a-msg-02', '5eed0000-0000-4000-8000-00000000000a',
        '5eed0000-0000-4000-8000-000000000001',
        'Thank you! The supine lift is getting easier. (synthetic)',
        now() - interval '2 hours');
-- The patient has seen the approval.
update public.notifications set read_at = now()
 where recipient_id = '5eed0000-0000-4000-8000-000000000002' and type = 'approval_decision';

select pg_temp.seed_act_as_admin();

commit;
