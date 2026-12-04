# Security and functionality review: `20261201000001_patient_invites.sql`

Reviewed locally by reading the SQL against the first migration. **Nothing was run**
(no Postgres or Supabase CLI here) and the remote database was not accessed. The pgTAP
tests below are written but unexecuted, so every "passed" below means "checked by
reading", not "tested".

Target project: `https://jyibhybrxxvkwbhzxqmk.supabase.co` (read from your local
`supabase.json`, host only). The live tests refuse any other project reference.
There is no `supabase/config.toml` or `.temp` link file, so `supabase db push` cannot
silently target another project: apply the SQL in the Kinetism-Dev SQL editor.

## What the migration creates

| Object | Purpose |
| --- | --- |
| `patient_invites` | One row per invitation: the SHA-256 hash of the code, owner patient record, expiry (7 days), status (`active`, `claimed`, `revoked`). |
| `patient_invite_attempts` | Failed claim attempts, used only for rate limiting. |
| `patient_invite_audit` | Who created, replaced, revoked or claimed which invitation, and when. |
| `create_patient_invite(patient)` | Assigned physiotherapist only. Returns the code once. |
| `revoke_patient_invite(patient)` | Assigned physiotherapist only. |
| `claim_patient_invite(code)` | The patient login enters the code; links the login to the record. |
| policy `patients_insert` (replaced) | Only a physiotherapist creating as themselves; patients can no longer create their own unassigned record. |

No existing row is updated or deleted, and no existing table is altered. The only
change to existing objects is replacing one policy.

## Findings and what was changed

| # | Finding | Severity | Fix |
| --- | --- | --- | --- |
| 1 | The **global** limit (200 failures per 15 minutes) added no security (the code has 96 random bits) but let anyone with a few accounts block every patient from claiming. | Medium (denial of service) | Removed. Replaced by a per-account daily cap: 5 failures in 15 minutes **and** 20 in 24 hours. |
| 2 | Create locked the patient row then the invitation rows; claim locked the invitation then the patient. Two simultaneous operations on one patient could **deadlock** (PostgreSQL would abort one). | Medium (reliability) | One fixed lock order everywhere: patient, then invitation. Claim now reads without a lock, locks the patient, locks the invitation, and re-checks status, expiry and link under the locks. |
| 3 | Two parallel claims by **one account** (two different codes) could both pass the "already linked" check; only the unique constraint would stop the second, with an error and no record of the attempt. Parallel wrong guesses could also slip past the counter. | Medium | A per-account advisory lock serialises claims by one account, so the checks and counters are race-free. The unique constraint stays as the last backstop. |
| 4 | A record with no active physiotherapist (assignment ended after the invitation was made) could still be claimed. | Low | The claim requires at least one active assignment. |
| 5 | The migration was not wrapped in a transaction, so a failure part-way in the SQL editor could leave half of it applied. | Low | `begin; ... commit;` added. |
| 6 | An unused index on the attempts table. | Trivial | Removed. |

No finding was a flaw that would let a patient link without a valid code.

## Checklist

1. **Functions, grants, RLS, authentication checks.** Passed by reading.
   Every function rejects a missing `auth.uid()`. Table privileges are revoked from
   `public`, `anon` and `authenticated`, then only the listed columns of
   `patient_invites` (never `token_hash`) and the audit table are readable. Attempts
   have no policy and no grant. Function `EXECUTE` is revoked from `public` and `anon`
   (Supabase's default privileges grant it to `anon` explicitly, which is why `anon`
   is named) and granted to `authenticated`.
2. **Only assigned physiotherapists create and revoke.** Passed. Both call
   `is_assigned_physio(patient)`: role must be physiotherapist **and** an active
   assignment must exist for this patient and this user.
3. **No self-linking without an invitation.** Passed. `patients.user_id` cannot be
   changed through the API (`patients_guard`). The only code path that sets it is
   `claim_patient_invite`, and only with a valid, active, unexpired code. The old
   self-insert policy is replaced, so a patient cannot create a record linked to
   themselves. Existing self-created records are left untouched.
4. **Hashing, single use, expiry, guessing.** Passed. 96 random bits from
   `gen_random_uuid()` (a CSPRNG); only `sha256` is stored and the column cannot be
   read by the API (a plain hash is enough for a 96-bit random code). One use: status
   moves to `claimed` in the same transaction as the link. Expiry: `expires_at` is
   checked at claim and shown as expired in the app. Guessing: 5 failures per
   15 minutes and 20 per 24 hours per account; a malformed code also counts. Guessing
   2^96 values is infeasible regardless of how many accounts are created.
5. **Simultaneous claims.** Passed by reading, and impossible to unit test in one
   session; see the manual test below. Two claims of one code serialise on the patient
   row; the second then sees `claimed` and gets `invalid`. Two codes by one account
   serialise on the advisory lock; `patients.user_id` is unique as the last backstop.
6. **SECURITY DEFINER safety.** Passed. All three set `search_path = ''`, qualify every
   table with `public.`, validate the caller before doing anything, and are executable
   by `authenticated` only. A pgTAP test asserts the pinned path and the grants.
   Inside them `current_user` is the function owner, which is why `patients_guard`
   (it only restricts the API roles) lets the claim set `user_id`.
7. **No overwrite or deletion of existing patient data.** Passed. The file contains
   no `update`, `delete` or `alter table` on existing data or tables. Applying it needs
   the first migration present.
10. **Project reference.** Passed: `jyibhybrxxvkwbhzxqmk`.

Residual risks (accepted or for you to decide):

* **Anyone holding the code can claim it.** The code is a bearer secret. Share it in
  person or by phone, not in a group chat. Mitigations: 7-day expiry, single use,
  revocation, the audit log. Option: ask patients for their full name at sign-up so the
  physiotherapist can recognise who claimed (the profile trigger already copies
  `full_name` from sign-up metadata).
* **No automatic notification to the physiotherapist when a code is claimed.** The
  patient card shows "linked" at the next refresh and the audit table records it.
* **Failed-attempt rows grow.** Bounded by sign-ups; an administrator may delete rows
  older than a day at any time.
* **Supabase gateway logs** may record request paths; keep code sharing off logged
  channels and avoid enabling statement logging with arguments.

## Test plan

### Local, before anything remote (recommended)

1. Install the Supabase CLI and Docker, run `supabase start`.
2. Apply both migrations locally, then `supabase test db`. Expected: `rls_access.test.sql`
   and `patient_invites.test.sql` pass. **Report failures to me; do not edit tests to pass.**
3. Concurrency, by hand, in two SQL sessions against the **local** database:
   session 1 `begin;` then run the claim steps as user X up to just before commit;
   session 2 claims the same code as user Y (it should wait); commit session 1;
   session 2 must return `invalid`. Repeat with one user and two codes.

### Remote, Kinetism-Dev, with email confirmation OFF (auto-confirm, development)

Dashboard: Authentication, Sign In / Providers, Email: turn **Confirm email** off.

1. Apply the migration in the SQL editor.
2. `cargo test live_00 -- --ignored --nocapture` (read-only preflight).
3. After you confirm: `cargo test live_ -- --ignored --nocapture --test-threads=1`.
   `live_invitations_create_revoke_and_claim` runs **all** steps: create, replace,
   revoke, wrong codes, lock-out, a successful claim by a fresh login, reuse refused.
4. In the app: create an invitation as Physio One, sign out, create an account,
   enter the code, check the patient screen opens, then check Physio One's card says linked.

### Remote, Kinetism-Dev, with email confirmation ON (as for real users)

1. Turn **Confirm email** on. Note the built-in email sender is limited (a few emails per
   hour, and only to project team addresses on new projects): for any real trial set up
   custom SMTP under Authentication, Emails.
2. Run the same live tests. The invitation test prints `SKIPPED the claim steps` (it cannot
   confirm a throwaway address); everything before that still runs.
3. Manual claim test: create an account with an inbox you control, confirm via the
   email, sign in, enter a code from the physiotherapist screen, confirm it links.
4. Negative manual checks: wrong code five times (locked message), expired code (change
   `expires_at` in the SQL editor on a synthetic record), revoked code.

## Cleanup strategy (never automatic)

`supabase/tests/cleanup_live_test_data.sql` handles synthetic patients, invitations
(with their audit rows), messages, assessments, measurements, plans, game sessions,
notifications and the throwaway logins `kin-live-<13 digits>(-b)?@example.test`. It is a
dry run ending in `rollback`; real deletion needs `apply = true`, the typed confirmation
text and `commit`. It aborts if a targeted record has any non-synthetic row under it,
or if the four expected accounts are not found. The four permanent test accounts and the
`SYN-A` / `SYN-B` records are never touched. Alternative for the throwaway logins only:
Dashboard, Authentication, Users, tick the `kin-live-` rows, Delete.

## What you must do before live testing

1. Review this file and the migration; tell me anything you want changed.
2. Decide the **Confirm email** setting for the test run (see above).
3. Optionally run the local pgTAP tests (needs the Supabase CLI and Docker).
4. Create the four synthetic accounts: `supabase/TEST_ACCOUNTS.md`.
5. Apply the migration yourself in the Kinetism-Dev SQL editor (not applied by me).
6. Run `live_00` and send me the output. Then confirm before the record-creating tests.

## Password reset and resend-confirmation before a real user trial

**Yes, both are needed before real users**, not before your own development testing.

* **Resend confirmation.** With **Confirm email** on, a lost, filtered or expired email
  leaves the patient unable to sign in; signing up again does not help because the
  address already exists. Without a resend button every such case needs you.
* **Password reset.** A forgotten password otherwise needs an administrator to reset it
  in the Dashboard, and patients cannot do that themselves.

Design for a desktop app (not built): there is no website to receive the email links, so
use the one-time **code** that Supabase can put in the same emails (the `{{ .Token }}`
placeholder in Authentication, Emails, Templates). The app calls `/auth/v1/resend`
(type `signup`) and `/auth/v1/recover`, then `/auth/v1/verify` with the typed code, then
sets the new password. Both are rate limited by Supabase; the Dashboard rate limits
and custom SMTP must be configured first. For a small supervised pilot a physiotherapist
or administrator resetting passwords by hand is an acceptable stop-gap.

## Local verification (Android work)

Run on 2026-12-05 against the **local Docker stack only** (Supabase CLI 3.5.0 through
`npx`, image `supabase/postgres:17.12.0.006`, project id `kinetism-local`). Nothing was
run against Kinetism-Dev (`jyibhybrxxvkwbhzxqmk`): no `link`, `db push`, `secrets set` or
`functions deploy`. The "checked by reading" statements above are now also backed by
these runs, for the local stack.

### Existing migrations: applied unchanged

`20261130000001_kinetism_schema.sql` and `20261201000001_patient_invites.sql` applied
cleanly to a fresh local database, first on `supabase start` and again on every
`supabase db reset`. **Neither file was changed.** (Their header comments still say they
were never run against a database; that remains true for every hosted database.)

### pgTAP results

| Suite | Fresh database | With `seed.sql` loaded |
| --- | --- | --- |
| `tests/rls_access.test.sql` | 26/26 pass | 26/26 pass after the test fix below (before: aborted at test 14) |
| `tests/patient_invites.test.sql` | 58/58 pass | 58/58 pass |
| `tests/android_push_and_overview.test.sql` (new) | 66/66 pass | 66/66 pass |

Command (always name the files; `tests/` also holds the manual remote scripts, which must
not run): `npx supabase@latest test db supabase/tests/rls_access.test.sql
supabase/tests/patient_invites.test.sql supabase/tests/android_push_and_overview.test.sql`.

Changes to existing test files (no assertion was weakened):

| File | Lines | Change and reason |
| --- | --- | --- |
| `tests/rls_access.test.sql` | 87-88 and 103-104 | The two admin-context checks `(select status from public.exercise_plans)` read **every** plan in the database. With the local seed loaded this raised "more than one row returned by a subquery" and aborted the suite. They now read the test's own plan (`where id = '20000000-...-0000000000a1'`), which is what they were checking. Test defect (not hermetic), not a migration bug. |
| `tests/rls_access.test.sql`, `tests/patient_invites.test.sql` | 3-4 | Header comment "NOT RUN YET" replaced by the local run date. Comment only. |

### Configuration

* `supabase init` (CLI 3.x) wrote `supabase/config.jsonc` (3.x uses JSONC instead of
  `config.toml`) and `supabase/.gitignore`. Changed: `project_id` = `kinetism-local`,
  `functions.push-notify.verify_jwt` = `false`; `auth.email.enable_confirmations` was
  already `false` (local stack only, commented as such).
* There is still **no link file** (`supabase/.temp/project-ref` does not exist), so
  `db push`, `secrets set` and `functions deploy` cannot silently target a project; the
  documented commands name it with `--remote=jyibhybrxxvkwbhzxqmk`.
* `.temp/`, `.branches/` and `.env` files are git-ignored (root and `supabase/.gitignore`).

### New: `20261205000001_android_push_and_overview.sql` (proposed, not applied)

Additive only (no existing row, table or policy changed): `pg_net`,
`device_push_tokens` + RLS + `register_push_token`, the `notifications_push` trigger,
`public.notifications` added to `supabase_realtime` (idempotent DO block), and the
`physio_patient_overview` view. Checked locally:

* Token isolation (other users cannot see, change, delete or forge rows; anon has no
  access; the owner column cannot be updated), upsert and token hand-over, refusal of
  empty tokens and of callers without a user id.
* The trigger is silent without the Vault secrets, queues exactly one POST with the
  `x-kinetism-secret` header when both exist and the recipient has a device, skips
  recipients without devices, and a failing request (invalid URL) never blocks the insert.
* End to end on the local stack: notification insert, trigger, `pg_net`, Kong, the
  `push-notify` function (`200 {"skipped":"fcm_not_configured"}`); with a throwaway fake
  service account the function loaded the device with the service-role key and counted
  the rejected Google OAuth call as failed. Wrong or missing secret: 401.
* Realtime: a patient subscribed to INSERTs on their notifications received the new row;
  a physiotherapist subscribing with the patient's `recipient_id` filter received nothing.
* The overview returns assigned patients to a physiotherapist and the own record to a
  patient; computed columns checked on a fixture (activity, 7-day sessions, unconfirmed
  assessments, pending plans, active plan, latest/previous confirmed grade, drop flag,
  latest provisional grade, affected side only, simulator rows ignored).

Residual risks and decisions for you:

* **`pg_net` grants.** On Supabase, enabling `pg_net` grants `anon` and `authenticated`
  usage on schema `net` (platform default; verified locally). Queued requests (including
  the `x-kinetism-secret` header, briefly, until the background worker sends them) and
  responses live there. They are not reachable through the API as long as `net` is not
  added to the exposed API schemas: never expose it. A hardening option is to revoke
  those grants.
* **Payload.** As specified, the trigger posts the whole notification row (including a
  reminder's `body`) to the Edge Function inside Supabase. The function never forwards
  it to FCM; pushes carry generic text and ids only. Sending only ids would be stricter.
* **Simulator data** is excluded from `sessions_last_7d` and `last_activity_at`
  (practice, not activity). Change the two `data_source = 'live'` filters if you want it counted.
* **Shared-secret rotation** needs two steps (function secret, then Vault); requests in
  between get 401 and are not retried (the notification row itself is unaffected).
* **Local stack exposure.** Docker publishes the local ports on all interfaces; the
  local database password is the public default `postgres`.
* The manual concurrency test (two sessions claiming one code, test plan step 3 above)
  was not part of this run and is still open.
