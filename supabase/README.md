# Kinetism Supabase backend (proposed, not applied)

Nothing in this folder has been applied to **Kinetism-Dev** or any other hosted project.
The three migrations, the seed and the pgTAP tests have only been run on the **local**
Docker stack (Supabase CLI 3.5.0, Postgres 17); see "Local development stack" below.

* `migrations/` version-controlled schema, grants and RLS policies.
* `tests/rls_access.test.sql`, `tests/patient_invites.test.sql`,
  `tests/android_push_and_overview.test.sql` pgTAP tests (synthetic users only).
* `seed.sql` synthetic demo data for the local stack only.
* `functions/push-notify/` Edge Function for Android push (not deployed).
* `config.jsonc` local stack configuration (written by `supabase init`; CLI 3.x uses
  `config.jsonc` instead of `config.toml`). It does not link any remote project.

## Setup you must do yourself

1. Create/confirm the **Kinetism-Dev** project in the Supabase Dashboard and wait until it is ready.
2. Review the migrations, then approve them. Apply them in order in the SQL editor (or with
   the CLI, naming the project explicitly: the repository is deliberately not linked).
   Run the pgTAP tests on the **local** stack first (see below).
3. Give the desktop app its **Project URL** and **Publishable key** (Dashboard, Project Settings,
   API Keys). Either set `KINETISM_SUPABASE_URL` and `KINETISM_SUPABASE_KEY`, or create
   `%APPDATA%\Kinetism\supabase.json`:

   ```json
   { "url": "https://<project-ref>.supabase.co", "publishable_key": "sb_publishable_..." }
   ```

   The app refuses a `service_role` / `sb_secret_` key. Never put a secret key or the
   database password in the app.
4. Physiotherapist accounts and therapist-patient assignments are created by a project admin
   (SQL editor), by design: nobody can grant themselves the role through the API.
   Example (replace the ids):

   ```sql
   update public.profiles set role = 'physiotherapist' where id = '<auth user id>';
   insert into public.physio_patient_assignments (physio_id, patient_id) values ('<physio id>', '<patient id>');
   update public.patients set user_id = '<patient auth user id>' where id = '<patient id>';
   ```

## Patient invitations (proposed, not applied)

* `migrations/20261201000001_patient_invites.sql` hash-only, single-use, 7-day invitation
  codes that link a patient's login to the record a physiotherapist created. It also stops
  patients from creating their own patient record. **Review, then approve before applying.**
* `tests/patient_invites.test.sql` pgTAP tests for it (passed on the local stack).
* `tests/setup_test_accounts.sql` + `TEST_ACCOUNTS.md` set up the four synthetic live-test accounts.
* `tests/cleanup_live_test_data.sql` dry-run-by-default cleanup of synthetic test data
  (never runs automatically; read its header before using it).

## Android support (proposed, not applied)

`migrations/20261205000001_android_push_and_overview.sql` is additive (new objects only;
no existing row, table or policy changes). **Review, then approve before applying.**

* `public.device_push_tokens` one row per FCM token (unique). RLS: a user reads, inserts,
  updates and deletes only their own rows; `anon` has no access.
* `public.register_push_token(p_token text) returns public.device_push_tokens` the app's
  way to register a token: upserts it for the signed-in user (a token last registered by
  another login on the same phone moves to the caller) and returns the row. REST:
  `POST /rest/v1/rpc/register_push_token` with `{"p_token": "..."}` returns one JSON object
  `{id, user_id, token, platform, created_at, updated_at, last_seen_at}`. Empty or
  over-long token: HTTP 400 (`22023`). To unregister on sign-out:
  `DELETE /rest/v1/device_push_tokens?token=eq.<token>`.
* Trigger `notifications_push` (after insert on `public.notifications`): queues a POST of
  the new row to the `push-notify` Edge Function with `pg_net`, only if both Vault secrets
  `kinetism_push_url` and `kinetism_push_secret` exist and the recipient has a registered
  device. Otherwise it does nothing; it never makes the insert fail.
* `public.notifications` is added to the `supabase_realtime` publication, so the app can
  subscribe to `postgres_changes` INSERTs filtered by `recipient_id=eq.<user id>`; RLS
  decides what each subscriber receives.
* View `public.physio_patient_overview` (`security_invoker`, so the existing RLS decides the
  rows: a physiotherapist sees assigned patients, a patient their own record). One row per
  patient:

  | Column | Type | Meaning |
  | --- | --- | --- |
  | `patient_id` | uuid | `patients.id` |
  | `patient_code`, `full_name`, `affected_side` | text | from `patients` |
  | `linked` | boolean | the record has a patient login |
  | `last_activity_at` | timestamptz | newest live game session, live measurement or assessment; null if none |
  | `sessions_last_7d` | integer | live game sessions in the last 7 days |
  | `unconfirmed_assessments` | integer | assessments with status `provisional` (any side) |
  | `pending_plans` | integer | plans with status `pending` |
  | `active_plan_valid_until` | timestamptz | `valid_until` of the currently valid approved plan; null if none |
  | `shoulder_confirmed_grade` / `elbow_confirmed_grade` | smallint | latest confirmed clinical grade |
  | `shoulder_confirmed_modifier` / `elbow_confirmed_modifier` | text | `plus`, `minus` or null |
  | `shoulder_confirmed_assessed_at` / `elbow_confirmed_assessed_at` | timestamptz | when that assessment was measured |
  | `shoulder_previous_confirmed_grade` / `elbow_previous_confirmed_grade` | smallint | the confirmed grade before it |
  | `shoulder_previous_confirmed_modifier` / `elbow_previous_confirmed_modifier` | text | its modifier |
  | `shoulder_grade_dropped` / `elbow_grade_dropped` | boolean | latest < previous (whole grades); false when either is missing |
  | `shoulder_provisional_grade` / `elbow_provisional_grade` | smallint | automatic grade of the latest unconfirmed assessment |
  | `shoulder_provisional_assessed_at` / `elbow_provisional_assessed_at` | timestamptz | when it was measured |

  Grades use the affected side when it is recorded. Simulator-labelled sessions and
  measurements are practice, not activity, and are not counted.
* `tests/android_push_and_overview.test.sql` pgTAP tests for all of the above.

## Push notifications (not deployed)

`functions/push-notify/` receives the trigger's POST, checks the `x-kinetism-secret` header,
and sends a generic FCM HTTP v1 message (no clinical details) to each registered device,
deleting tokens FCM reports as gone. Without `FCM_SERVICE_ACCOUNT_JSON` it answers
`{"skipped":"fcm_not_configured"}`. Details, local testing and unit tests:
`functions/push-notify/README.md`.

To enable push on Kinetism-Dev, **you** run (after the migration is applied; full steps in
the function README):

1. Function secrets: `KINETISM_PUSH_SECRET` (a long random value) and
   `FCM_SERVICE_ACCOUNT_JSON` (the Firebase service-account key JSON), in the Dashboard
   (Edge Functions, Secrets) or with
   `npx supabase@latest secrets set --remote=jyibhybrxxvkwbhzxqmk KINETISM_PUSH_SECRET=... FCM_SERVICE_ACCOUNT_JSON=...`.
2. Deploy: `npx supabase@latest functions deploy push-notify --remote=jyibhybrxxvkwbhzxqmk --no-verify-jwt`.
3. SQL editor (the same shared secret as step 1):

   ```sql
   select vault.create_secret('https://jyibhybrxxvkwbhzxqmk.supabase.co/functions/v1/push-notify', 'kinetism_push_url');
   select vault.create_secret('<the shared secret>', 'kinetism_push_secret');
   ```

Until step 3 the trigger stays silent. (`--remote=<ref>` is the CLI 3.x flag; 2.x used
`--project-ref`.)

## Local development stack

Everything here runs in Docker on this computer only. It never touches Kinetism-Dev.

Prerequisites: Docker Desktop running (`docker info`), Node.js (for `npx`). Run all
commands from the repository root.

```powershell
# start (first run pulls about 5 GB of images); only the services the apps need
npx supabase@latest start -x studio,imgproxy,storage-api,logflare,vector,supavisor,postgres-meta
npx supabase@latest status          # URLs and local keys
npx supabase@latest stop            # stop, keep the data
npx supabase@latest db reset        # wipe, re-apply all migrations, re-run seed.sql
npx supabase@latest migration up    # apply new migrations without wiping
```

Started services: Postgres, Auth, PostgREST, Realtime, Kong (API gateway), Edge Runtime
and Mailpit (local mail catcher, <http://127.0.0.1:54324>). Email confirmation is off for
the local stack only (`config.jsonc`).

| What | Local value |
| --- | --- |
| API URL | `http://127.0.0.1:54321` (Android emulator: `http://10.0.2.2:54321`; USB phone: `adb reverse tcp:54321 tcp:54321`, then `http://127.0.0.1:54321`) |
| Publishable key | `sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH` |
| Anon key (legacy JWT) | shown by `npx supabase@latest status` |
| Database | `127.0.0.1:54322`, database and user `postgres` (full connection string: `npx supabase@latest status`) |

These are the CLI's public local defaults, not secrets of any real project. The API is
plain HTTP, so Android debug builds must allow cleartext traffic to these hosts. Docker
publishes the ports on all network interfaces: on an untrusted network, stop the stack
or block ports 54321 to 54324 in the Windows firewall.

**Tests.** Always name the three pgTAP files: `supabase/tests` also holds manual scripts
for the hosted project (`setup_test_accounts.sql`, `cleanup_live_test_data.sql`,
`verify_after_apply.sql`) that are not tests and must not run.

```powershell
npx supabase@latest test db supabase/tests/rls_access.test.sql supabase/tests/patient_invites.test.sql supabase/tests/android_push_and_overview.test.sql
```

The tests run in a transaction that is rolled back and pass with or without the seed.

**Seed users** (`seed.sql`, SYNTHETIC, LOCAL ONLY; the password is public, never reuse it):

| Login | Role | Password |
| --- | --- | --- |
| `physio@kinetism.local` | physiotherapist, assigned to SYN-A and SYN-B | `kinetism-local-demo` |
| `patient@kinetism.local` | patient, linked to Demo Patient A (SYN-A, right side) | `kinetism-local-demo` |

Demo Patient B (SYN-B) has no login (use it to try invitations). Patient A has three weeks
of history: 7 assessments (shoulder grade 2 to 3; 2 still unconfirmed), 10 measurements,
one approved level 2 plan (pnf_d1, pnf_d2, tabletop_slide, supine_lift; active-assisted,
8 reps, caregiver required), 25 game sessions on 16 days (scores 55 to 90), 2 messages and
5 notifications. Never run `seed.sql` against a hosted project, and never use
`supabase db push --include-seed`.
