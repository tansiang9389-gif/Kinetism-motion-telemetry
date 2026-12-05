// Kinetism push-notify Edge Function (development prototype, not a validated medical
// device).
//
// Called by the database trigger public.notifications_push (pg_net) with one
// public.notifications row as the JSON body and the shared secret in the
// x-kinetism-secret header. Sends a generic FCM message to every Android device the
// recipient registered (public.device_push_tokens) and deletes the tokens FCM reports
// as gone. Deployed with --no-verify-jwt: the shared secret protects it.
//
// Environment: KINETISM_PUSH_SECRET (required), FCM_SERVICE_ACCOUNT_JSON (optional; without
// it every call answers {"skipped":"fcm_not_configured"}), SUPABASE_URL and
// SUPABASE_SERVICE_ROLE_KEY (injected by the platform).

import { createClient } from "@supabase/supabase-js";
import {
  buildMessage,
  FcmClient,
  parseNotification,
  parseServiceAccount,
  secretsMatch,
  type SendOutcome,
} from "./push.ts";

function json(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

// Kept while this worker lives, so the OAuth access token is reused until it expires.
let fcm: FcmClient | null = null;

Deno.serve(async (req) => {
  if (req.method !== "POST") return json(405, { error: "method_not_allowed" });

  const expected = Deno.env.get("KINETISM_PUSH_SECRET") ?? "";
  const given = req.headers.get("x-kinetism-secret") ?? "";
  if (expected === "" || !(await secretsMatch(given, expected))) {
    return json(401, { error: "unauthorized" });
  }

  let body: unknown;
  try {
    body = await req.json();
  } catch {
    return json(400, { error: "invalid_json" });
  }
  const notification = parseNotification(body);
  if (!notification) return json(400, { error: "invalid_notification" });

  const serviceAccountJson = Deno.env.get("FCM_SERVICE_ACCOUNT_JSON") ?? "";
  if (serviceAccountJson.trim() === "") return json(200, { skipped: "fcm_not_configured" });
  let client: FcmClient;
  try {
    client = fcm ??= new FcmClient(parseServiceAccount(serviceAccountJson));
  } catch (e) {
    console.error(`push-notify: ${(e as Error).message}`);
    return json(500, { error: "fcm_misconfigured" });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceRoleKey) {
    console.error("push-notify: SUPABASE_URL or SUPABASE_SERVICE_ROLE_KEY is missing");
    return json(500, { error: "server_misconfigured" });
  }
  const supabase = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: rows, error } = await supabase
    .from("device_push_tokens")
    .select("token")
    .eq("user_id", notification.recipient_id);
  if (error) {
    console.error(`push-notify: token lookup failed: ${error.message}`);
    return json(500, { error: "token_lookup_failed" });
  }
  const tokens = (rows ?? []).map((r) => r.token as string);
  if (tokens.length === 0) return json(200, { sent: 0, failed: 0, removed: 0 });

  const outcomes = await Promise.all(tokens.map(async (token): Promise<SendOutcome> => {
    try {
      return await client.send(buildMessage(token, notification));
    } catch (e) {
      console.error(`push-notify: send failed: ${(e as Error).message}`);
      return { outcome: "failed", status: 0 };
    }
  }));

  const gone = tokens.filter((_, i) => outcomes[i].outcome === "unregistered");
  let removed = 0;
  if (gone.length > 0) {
    const { error: deleteError, count } = await supabase
      .from("device_push_tokens")
      .delete({ count: "exact" })
      .in("token", gone);
    if (deleteError) {
      console.error(`push-notify: could not delete stale tokens: ${deleteError.message}`);
    } else {
      removed = count ?? 0;
    }
  }
  const sent = outcomes.filter((o) => o.outcome === "sent").length;
  const failed = outcomes.length - sent - gone.length;
  // Counts only: never log tokens, secrets or notification text.
  console.log(JSON.stringify({
    notification_id: notification.id,
    type: notification.type,
    devices: tokens.length,
    sent,
    failed,
    removed,
  }));
  return json(200, { sent, failed, removed });
});
