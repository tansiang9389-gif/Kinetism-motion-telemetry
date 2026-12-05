// Unit tests for push.ts (no network, no secrets: a throwaway RSA key and a fake fetch).
// Run: deno test supabase/functions/push-notify/push.test.ts

import {
  ANDROID_CHANNEL_ID,
  buildMessage,
  FCM_SCOPE,
  FcmClient,
  GOOGLE_TOKEN_URI,
  type NotificationRow,
  parseNotification,
  parseServiceAccount,
  PUSH_TEXT,
  secretsMatch,
  signServiceAccountJwt,
} from "./push.ts";

function assert(cond: unknown, msg: string): asserts cond {
  if (!cond) throw new Error(msg);
}
function assertEquals<T>(actual: T, expected: T, msg = "") {
  const a = JSON.stringify(actual);
  const e = JSON.stringify(expected);
  if (a !== e) throw new Error(`${msg}\n  actual:   ${a}\n  expected: ${e}`);
}

const ROW: NotificationRow = {
  id: "33000000-0000-0000-0000-0000000000e2",
  recipient_id: "00000000-0000-0000-0000-0000000000e1",
  patient_id: "30000000-0000-0000-0000-0000000000e1",
  type: "reminder",
  related_table: null,
  related_id: null,
};

function b64urlDecode(s: string): Uint8Array<ArrayBuffer> {
  const b64 = s.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (s.length % 4)) % 4);
  return Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
}

async function throwawayServiceAccount() {
  const pair = await crypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256",
    },
    true,
    ["sign", "verify"],
  );
  const der = new Uint8Array(await crypto.subtle.exportKey("pkcs8", pair.privateKey));
  let bin = "";
  for (const b of der) bin += String.fromCharCode(b);
  // PEM armour for the key generated above; the label is split out so secret scanners
  // do not mistake this template for a committed key.
  const label = "PRIVATE KEY";
  const pem = `-----BEGIN ${label}-----\n${
    btoa(bin).match(/.{1,64}/g)!.join("\n")
  }\n-----END ${label}-----\n`;
  const json = JSON.stringify({
    type: "service_account",
    project_id: "kinetism-test",
    private_key_id: "test-key-id",
    private_key: pem,
    client_email: "push@kinetism-test.iam.gserviceaccount.com",
  });
  return { sa: parseServiceAccount(json), publicKey: pair.publicKey };
}

type Call = { url: string; init: RequestInit };

function fakeFetch(responses: Array<(call: Call) => Response>) {
  const calls: Call[] = [];
  const fn = (url: string, init: RequestInit) => {
    const call = { url, init };
    calls.push(call);
    const next = responses.shift();
    if (!next) throw new Error(`unexpected request to ${url}`);
    return Promise.resolve(next(call));
  };
  return { fn, calls };
}

const jsonResponse = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
const oauthOk = (token: string) => () =>
  jsonResponse(200, { access_token: token, expires_in: 3599, token_type: "Bearer" });
const fcmError = (status: number, statusText: string, errorCode?: string) => () =>
  jsonResponse(status, {
    error: {
      code: status,
      status: statusText,
      details: errorCode
        ? [{ "@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", errorCode }]
        : [],
    },
  });

Deno.test("parseNotification accepts a notification row and rejects anything else", () => {
  assertEquals(parseNotification({ ...ROW, body: "x", created_at: "2026-12-05T00:00:00Z" }), ROW);
  assertEquals(parseNotification({ ...ROW, patient_id: undefined }), { ...ROW, patient_id: null });
  for (
    const bad of [
      null,
      [],
      "x",
      { ...ROW, id: "nope" },
      { ...ROW, recipient_id: undefined },
      { ...ROW, type: "grade_dropped" },
      { ...ROW, related_id: 42 },
    ]
  ) {
    assertEquals(parseNotification(bad), null, `should reject ${JSON.stringify(bad)}`);
  }
});

Deno.test("secretsMatch is true only for the identical secret", async () => {
  assert(await secretsMatch("local-test", "local-test"), "same secret");
  assert(!(await secretsMatch("local-tesT", "local-test")), "different case");
  assert(!(await secretsMatch("", "local-test")), "empty");
  assert(!(await secretsMatch("local-test-longer", "local-test")), "longer");
});

Deno.test("buildMessage is generic and carries only ids in data", () => {
  const msg = buildMessage("device-token", { ...ROW, type: "message" });
  assertEquals(msg.message.notification, PUSH_TEXT.message);
  assertEquals(msg.message.data, {
    type: "message",
    notification_id: ROW.id,
    patient_id: ROW.patient_id!,
    related_table: "",
    related_id: "",
  });
  assertEquals(msg.message.android, {
    priority: "HIGH",
    notification: { channel_id: ANDROID_CHANNEL_ID },
  });
  assertEquals(ANDROID_CHANNEL_ID, "kinetism_updates");
  for (const v of Object.values(msg.message.data)) assert(typeof v === "string", "string data");
});

Deno.test("the service-account JWT is RS256-signed for the FCM scope", async () => {
  const { sa, publicKey } = await throwawayServiceAccount();
  const jwt = await signServiceAccountJwt(sa, 1_800_000_000);
  const [h, c, s] = jwt.split(".");
  const header = JSON.parse(new TextDecoder().decode(b64urlDecode(h)));
  const claims = JSON.parse(new TextDecoder().decode(b64urlDecode(c)));
  assertEquals(header, { alg: "RS256", typ: "JWT", kid: "test-key-id" });
  assertEquals(claims, {
    iss: sa.client_email,
    scope: FCM_SCOPE,
    aud: GOOGLE_TOKEN_URI,
    iat: 1_800_000_000,
    exp: 1_800_003_600,
  });
  const valid = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    publicKey,
    b64urlDecode(s),
    new TextEncoder().encode(`${h}.${c}`),
  );
  assert(valid, "signature verifies with the public key");
});

Deno.test("parseServiceAccount rejects incomplete keys", () => {
  for (const raw of ["", "{}", '{"project_id":"p","client_email":"e"}']) {
    let threw = false;
    try {
      parseServiceAccount(raw);
    } catch {
      threw = true;
    }
    assert(threw, `should reject ${raw}`);
  }
});

Deno.test("FcmClient exchanges the JWT once and caches the access token", async () => {
  const { sa } = await throwawayServiceAccount();
  const f = fakeFetch([
    oauthOk("at-1"),
    () => jsonResponse(200, { name: "m1" }),
    () => jsonResponse(200, { name: "m2" }),
  ]);
  let now = 1_800_000_000_000;
  const client = new FcmClient(sa, f.fn, () => now);
  assertEquals(await client.send(buildMessage("t1", ROW)), { outcome: "sent" });
  now += 30 * 60 * 1000;
  assertEquals(await client.send(buildMessage("t2", ROW)), { outcome: "sent" });

  assertEquals(f.calls.map((c) => c.url), [
    GOOGLE_TOKEN_URI,
    "https://fcm.googleapis.com/v1/projects/kinetism-test/messages:send",
    "https://fcm.googleapis.com/v1/projects/kinetism-test/messages:send",
  ]);
  const form = new URLSearchParams(f.calls[0].init.body as string);
  assertEquals(form.get("grant_type"), "urn:ietf:params:oauth:grant-type:jwt-bearer");
  assert((form.get("assertion") ?? "").split(".").length === 3, "a JWT assertion");
  const headers = f.calls[1].init.headers as Record<string, string>;
  assertEquals(headers.Authorization, "Bearer at-1");
  assertEquals(JSON.parse(f.calls[2].init.body as string).message.token, "t2");
});

Deno.test("FcmClient refreshes an expired token and retries once on 401", async () => {
  const { sa } = await throwawayServiceAccount();
  let now = 1_800_000_000_000;
  const f = fakeFetch([
    oauthOk("at-1"),
    () => jsonResponse(200, {}),
    oauthOk("at-2"), // the first token expired
    fcmError(401, "UNAUTHENTICATED"),
    oauthOk("at-3"),
    () => jsonResponse(200, {}),
  ]);
  const client = new FcmClient(sa, f.fn, () => now);
  assertEquals(await client.send(buildMessage("t", ROW)), { outcome: "sent" });
  now += 3600 * 1000;
  assertEquals(await client.send(buildMessage("t", ROW)), { outcome: "sent" });
  const auth = f.calls
    .filter((c) => c.url !== GOOGLE_TOKEN_URI)
    .map((c) => (c.init.headers as Record<string, string>).Authorization);
  assertEquals(auth, ["Bearer at-1", "Bearer at-2", "Bearer at-3"]);
});

Deno.test("FcmClient reports gone tokens and other failures separately", async () => {
  const { sa } = await throwawayServiceAccount();
  const f = fakeFetch([
    oauthOk("at"),
    fcmError(404, "NOT_FOUND", "UNREGISTERED"),
    fcmError(404, "NOT_FOUND"),
    fcmError(400, "INVALID_ARGUMENT", "INVALID_ARGUMENT"),
    fcmError(503, "UNAVAILABLE", "UNAVAILABLE"),
  ]);
  const client = new FcmClient(sa, f.fn, () => 1_800_000_000_000);
  assertEquals(await client.send({}), { outcome: "unregistered", status: 404 });
  assertEquals(await client.send({}), { outcome: "unregistered", status: 404 });
  assertEquals(await client.send({}), {
    outcome: "failed",
    status: 400,
    code: "INVALID_ARGUMENT",
  });
  assertEquals(await client.send({}), { outcome: "failed", status: 503, code: "UNAVAILABLE" });
});
