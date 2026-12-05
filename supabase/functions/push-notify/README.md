# push-notify Edge Function (proposed, not deployed)

Sends a **generic** Android push (FCM HTTP v1) when a row is inserted into
`public.notifications`. Nothing here has been deployed to Kinetism-Dev; it was only
served and tested on the local stack.

```
notifications INSERT ──trigger notifications_push──► pg_net POST (after commit)
   ──► /functions/v1/push-notify (x-kinetism-secret) ──► FCM ──► the recipient's phones
```

* Called only by the database trigger `public.notifications_push`
  (migration `20261205000001_android_push_and_overview.sql`). The trigger does nothing
  unless both Vault secrets `kinetism_push_url` and `kinetism_push_secret` exist and the
  recipient has a registered device; it never makes the insert fail.
* Request: `POST`, header `x-kinetism-secret: <shared secret>`, body = the notification
  row as JSON. Anything else: 405 (not POST), 401 (secret wrong or missing, compared in
  constant time), 400 (not a notification row).
* Without `FCM_SERVICE_ACCOUNT_JSON` it answers `200 {"skipped":"fcm_not_configured"}`.
* Otherwise it loads the recipient's rows from `public.device_push_tokens` with the
  service-role key, mints a Google OAuth token from the service account (RS256 JWT,
  WebCrypto, cached in memory until expiry), sends one FCM message per device and
  answers `200 {"sent":n,"failed":n,"removed":n}`. Tokens FCM reports as
  `UNREGISTERED` / `NOT_FOUND` are deleted.
* Push content is generic on purpose. Title and body depend only on the type
  (`plan_pending`, `approval_decision`, `plan_change`, `reminder`, `message`); no
  names, grades, plan contents or message text. `data` holds only ids:
  `type`, `notification_id`, `patient_id`, `related_table`, `related_id` (all strings,
  `""` when empty). Android: priority `HIGH`, channel id `kinetism_updates` (the app
  must create this notification channel).
* Logs contain counts only, never tokens, secrets or notification text.

Files: `index.ts` (handler), `push.ts` (helpers), `push.test.ts` (unit tests, no
network), `deno.json` (import map for `jsr:@supabase/supabase-js@2`).

## Local testing

The local stack serves every function automatically. To test with a secret, put it in
an env file **outside the repository** and serve with it:

```powershell
Set-Content -Path "$env:USERPROFILE\kinetism-push.env" -Value "KINETISM_PUSH_SECRET=local-test"
npx supabase@latest functions serve --env-file "$env:USERPROFILE\kinetism-push.env"
# in another window:
curl.exe -i -X POST http://127.0.0.1:54321/functions/v1/push-notify -H "x-kinetism-secret: wrong" -d "{}"
#   -> 401
# right secret, no FCM configured -> 200 {"skipped":"fcm_not_configured"}
Remove-Item "$env:USERPROFILE\kinetism-push.env"
```

To let the local database call it (optional), create the two Vault secrets in the
local database only (`http://kong:8000` is the gateway as seen from the database
container); `npx supabase db reset` removes them again:

```sql
select vault.create_secret('http://kong:8000/functions/v1/push-notify', 'kinetism_push_url');
select vault.create_secret('local-test', 'kinetism_push_secret');
```

Unit tests (Deno 2; no network, a throwaway RSA key):

```powershell
cd supabase\functions\push-notify
npx deno@2 test push.test.ts
```

## Enabling push on Kinetism-Dev (you run these; nothing was run remotely)

Prerequisites: the migration `20261205000001_android_push_and_overview.sql` is reviewed
and applied, a Firebase project exists with the Android app registered, and the CLI is
logged in (`npx supabase@latest login`). The repository is deliberately **not linked**,
so every remote command below names the project explicitly with
`--remote=jyibhybrxxvkwbhzxqmk` (CLI 3.x; older 2.x CLIs call it `--project-ref`).

1. **Firebase service account.** Firebase console, Project settings, Service accounts,
   *Generate new private key*. Keep the JSON file outside the repository (the root
   `.gitignore` also ignores `*service-account*.json`). Never paste it into chat.
2. **Shared secret.** Generate a long random value and keep it for step 5:

   ```powershell
   $secret = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
   ```

3. **Function secrets.** Easiest: Dashboard, Edge Functions, Secrets, add
   `KINETISM_PUSH_SECRET` (the value from step 2) and `FCM_SERVICE_ACCOUNT_JSON` (paste
   the whole JSON file). Or with the CLI, through a temporary env file outside the
   repository:

   ```powershell
   $sa = Get-Content -Raw C:\path\outside\repo\firebase-service-account.json | ConvertFrom-Json | ConvertTo-Json -Compress -Depth 10
   $envFile = "$env:USERPROFILE\kinetism-push-secrets.env"
   Set-Content -Path $envFile -Encoding ascii -Value @("KINETISM_PUSH_SECRET=$secret", "FCM_SERVICE_ACCOUNT_JSON='$sa'")
   npx supabase@latest secrets set --remote=jyibhybrxxvkwbhzxqmk --env-file $envFile
   Remove-Item $envFile
   ```

   `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` are injected by the platform. The
   function uses the legacy `service_role` key; if you disable legacy API keys, adapt it
   first.
4. **Deploy** without JWT verification (the shared secret protects it):

   ```powershell
   npx supabase@latest functions deploy push-notify --remote=jyibhybrxxvkwbhzxqmk --no-verify-jwt
   ```

5. **Vault secrets** (SQL editor of Kinetism-Dev; the same secret as step 2):

   ```sql
   select vault.create_secret('https://jyibhybrxxvkwbhzxqmk.supabase.co/functions/v1/push-notify',
                              'kinetism_push_url');
   select vault.create_secret('<the shared secret>', 'kinetism_push_secret');
   ```

   From this moment every new notification for a user with a registered device is
   pushed. To pause push, delete either Vault secret
   (`delete from vault.secrets where name = 'kinetism_push_secret';`).
6. **Check.** Register a device from the Android app, create a reminder for that
   patient, then look at the last responses (pg_net keeps them for about six hours):

   ```sql
   select id, status_code, content, error_msg, created from net._http_response
   order by id desc limit 5;
   ```

   `200 {"sent":1,...}` means FCM accepted it. Edge Function logs show counts only.

Rotating the shared secret: set the new `KINETISM_PUSH_SECRET`, then
`select vault.update_secret(id, '<new secret>') from vault.secrets where name = 'kinetism_push_secret';`
(requests in between answer 401 and are not retried).
