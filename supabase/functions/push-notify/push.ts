// Helpers for the push-notify Edge Function (development prototype, not a validated
// medical device): request checks, generic push text, and FCM HTTP v1 sending with a
// service-account OAuth token (RS256 JWT signed with WebCrypto).
//
// Push payloads stay generic on purpose: no names, grades, plan contents or message
// text ever leave the project in a push. The app fetches details after sign-in.

export const NOTIFICATION_TYPES = [
  "plan_pending",
  "approval_decision",
  "plan_change",
  "reminder",
  "message",
] as const;
export type NotificationType = (typeof NOTIFICATION_TYPES)[number];

/** The fields of a public.notifications row that push-notify uses. */
export interface NotificationRow {
  id: string;
  recipient_id: string;
  patient_id: string | null;
  type: NotificationType;
  related_table: string | null;
  related_id: string | null;
}

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function nullableString(v: unknown): string | null | undefined {
  if (v === null || v === undefined) return null;
  return typeof v === "string" ? v : undefined;
}

/** Validates the trigger's JSON body (one notification row); null when malformed. */
export function parseNotification(body: unknown): NotificationRow | null {
  if (typeof body !== "object" || body === null || Array.isArray(body)) return null;
  const r = body as Record<string, unknown>;
  if (typeof r.id !== "string" || !UUID_RE.test(r.id)) return null;
  if (typeof r.recipient_id !== "string" || !UUID_RE.test(r.recipient_id)) return null;
  if (!(NOTIFICATION_TYPES as readonly unknown[]).includes(r.type)) return null;
  const patient_id = nullableString(r.patient_id);
  const related_table = nullableString(r.related_table);
  const related_id = nullableString(r.related_id);
  if (patient_id === undefined || related_table === undefined || related_id === undefined) {
    return null;
  }
  return {
    id: r.id,
    recipient_id: r.recipient_id,
    patient_id,
    type: r.type as NotificationType,
    related_table,
    related_id,
  };
}

/** Constant-time comparison of the shared secret (both sides hashed to equal length). */
export async function secretsMatch(given: string, expected: string): Promise<boolean> {
  const enc = new TextEncoder();
  const [a, b] = await Promise.all([
    crypto.subtle.digest("SHA-256", enc.encode(given)),
    crypto.subtle.digest("SHA-256", enc.encode(expected)),
  ]);
  const x = new Uint8Array(a);
  const y = new Uint8Array(b);
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

/** Visible push text per notification type. Generic by design. */
export const PUSH_TEXT: Record<NotificationType, { title: string; body: string }> = {
  plan_pending: {
    title: "Exercise plan to review",
    body: "A proposed exercise plan is waiting for review. Open Kinetism to see it.",
  },
  approval_decision: {
    title: "Exercise plan reviewed",
    body: "Your exercise plan has been reviewed. Open Kinetism to see it.",
  },
  plan_change: {
    title: "Exercise plan updated",
    body: "Your exercise plan has changed. Open Kinetism to see it.",
  },
  reminder: {
    title: "Reminder",
    body: "You have a new reminder. Open Kinetism to see it.",
  },
  message: {
    title: "New message",
    body: "You have a new message. Open Kinetism to read it.",
  },
};

export const ANDROID_CHANNEL_ID = "kinetism_updates";

/** One FCM HTTP v1 request body. Data values are strings; a missing value is "". */
export function buildMessage(token: string, n: NotificationRow) {
  const text = PUSH_TEXT[n.type];
  return {
    message: {
      token,
      notification: { title: text.title, body: text.body },
      data: {
        type: n.type,
        notification_id: n.id,
        patient_id: n.patient_id ?? "",
        related_table: n.related_table ?? "",
        related_id: n.related_id ?? "",
      },
      android: { priority: "HIGH", notification: { channel_id: ANDROID_CHANNEL_ID } },
    },
  };
}

// ------------------------------------------------------------------ FCM sending

export const GOOGLE_TOKEN_URI = "https://oauth2.googleapis.com/token";
export const FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
const REQUEST_TIMEOUT_MS = 10_000;

export interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
  private_key_id?: string;
}

/** Reads the Firebase service-account key JSON (FCM_SERVICE_ACCOUNT_JSON). */
export function parseServiceAccount(raw: string): ServiceAccount {
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    throw new Error("FCM_SERVICE_ACCOUNT_JSON is not valid JSON");
  }
  const sa = (parsed ?? {}) as Record<string, unknown>;
  for (const key of ["project_id", "client_email", "private_key"]) {
    if (typeof sa[key] !== "string" || sa[key] === "") {
      throw new Error(`FCM_SERVICE_ACCOUNT_JSON has no ${key}`);
    }
  }
  return {
    project_id: sa.project_id as string,
    client_email: sa.client_email as string,
    private_key: sa.private_key as string,
    private_key_id: typeof sa.private_key_id === "string" ? sa.private_key_id : undefined,
  };
}

function base64url(bytes: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

const base64urlJson = (v: unknown) => base64url(new TextEncoder().encode(JSON.stringify(v)));

async function importPrivateKey(pem: string): Promise<CryptoKey> {
  const b64 = pem
    .replace(/\\n/g, "")
    .replace(/-----(BEGIN|END) PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const der = Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
  return await crypto.subtle.importKey(
    "pkcs8",
    der,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
}

/** The signed JWT a service account exchanges for an OAuth access token. */
export async function signServiceAccountJwt(
  sa: ServiceAccount,
  nowSeconds: number,
): Promise<string> {
  const header: Record<string, string> = { alg: "RS256", typ: "JWT" };
  if (sa.private_key_id) header.kid = sa.private_key_id;
  const claims = {
    iss: sa.client_email,
    scope: FCM_SCOPE,
    aud: GOOGLE_TOKEN_URI,
    iat: nowSeconds,
    exp: nowSeconds + 3600,
  };
  const input = `${base64urlJson(header)}.${base64urlJson(claims)}`;
  const key = await importPrivateKey(sa.private_key);
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(input),
  );
  return `${input}.${base64url(new Uint8Array(signature))}`;
}

export type FetchFn = (url: string, init: RequestInit) => Promise<Response>;

export type SendOutcome =
  | { outcome: "sent" }
  // FCM says the token is gone (UNREGISTERED / NOT_FOUND): the caller deletes it.
  | { outcome: "unregistered"; status: number }
  | { outcome: "failed"; status: number; code?: string };

interface FcmError {
  status?: string;
  errorCode?: string;
}

async function readFcmError(res: Response): Promise<FcmError> {
  try {
    const body = (await res.json()) as {
      error?: { status?: unknown; details?: Array<{ errorCode?: unknown }> };
    };
    const status = typeof body?.error?.status === "string" ? body.error.status : undefined;
    const errorCode = (body?.error?.details ?? [])
      .map((d) => d?.errorCode)
      .find((c): c is string => typeof c === "string");
    return { status, errorCode };
  } catch {
    return {};
  }
}

/** FCM HTTP v1 client. Caches the access token in memory until shortly before expiry. */
export class FcmClient {
  readonly serviceAccount: ServiceAccount;
  #fetch: FetchFn;
  #now: () => number;
  #token: { value: string; expiresAt: number } | null = null;
  #pending: Promise<string> | null = null;

  constructor(
    serviceAccount: ServiceAccount,
    fetchFn: FetchFn = (url, init) => fetch(url, init),
    now: () => number = Date.now,
  ) {
    this.serviceAccount = serviceAccount;
    this.#fetch = fetchFn;
    this.#now = now;
  }

  accessToken(): Promise<string> {
    if (this.#token && this.#now() < this.#token.expiresAt - 60_000) {
      return Promise.resolve(this.#token.value);
    }
    // Parallel sends share one token request.
    this.#pending ??= this.#fetchToken().finally(() => {
      this.#pending = null;
    });
    return this.#pending;
  }

  invalidate(): void {
    this.#token = null;
  }

  async #fetchToken(): Promise<string> {
    const issuedAt = this.#now();
    const assertion = await signServiceAccountJwt(
      this.serviceAccount,
      Math.floor(issuedAt / 1000),
    );
    const res = await this.#fetch(GOOGLE_TOKEN_URI, {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
        assertion,
      }).toString(),
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
    if (!res.ok) {
      await res.body?.cancel();
      throw new Error(`Google OAuth token request failed (HTTP ${res.status})`);
    }
    const data = (await res.json()) as { access_token?: unknown; expires_in?: unknown };
    if (typeof data.access_token !== "string" || data.access_token === "") {
      throw new Error("Google OAuth response has no access_token");
    }
    const ttlSeconds = typeof data.expires_in === "number" && data.expires_in > 0
      ? data.expires_in
      : 3600;
    this.#token = { value: data.access_token, expiresAt: issuedAt + ttlSeconds * 1000 };
    return data.access_token;
  }

  /** Sends one message; on HTTP 401 retries once with a fresh access token. */
  async send(message: unknown): Promise<SendOutcome> {
    const url = `https://fcm.googleapis.com/v1/projects/${
      encodeURIComponent(this.serviceAccount.project_id)
    }/messages:send`;
    for (let attempt = 1;; attempt++) {
      const res = await this.#fetch(url, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${await this.accessToken()}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify(message),
        signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
      });
      if (res.ok) {
        await res.body?.cancel();
        return { outcome: "sent" };
      }
      const error = await readFcmError(res);
      if (res.status === 401 && attempt === 1) {
        this.invalidate();
        continue;
      }
      if (error.errorCode === "UNREGISTERED" || error.status === "NOT_FOUND") {
        return { outcome: "unregistered", status: res.status };
      }
      return { outcome: "failed", status: res.status, code: error.errorCode ?? error.status };
    }
  }
}
