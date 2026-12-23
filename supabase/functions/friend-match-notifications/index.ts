// ARC-21: Friend Match privacy-safe notification dispatcher.
//
// Deploy with verify_jwt = true (see supabase/config.toml):
//   [functions.friend-match-notifications]
//   verify_jwt = true
//
// Server-only: the gateway validates the JWT signature, and this function
// additionally requires the service_role claim, so end-user clients can
// never dispatch pushes to other users. Provider credentials (FCM) live
// in Supabase secrets only, never in this repo or the APK.
//
// Behaviour, in order:
//   1. Reject secret-bearing request keys (room codes/passwords/tokens).
//   2. Build the payload by whitelist via _shared/friend-match-push-payload
//      (generic copy only; zero room codes or passwords).
//   3. Foreground suppression: if the recipient is foregrounded on the
//      entity, record SUPPRESSED_FOREGROUND and do not send.
//   4. Dedupe: claim the dedupe_key in fm_notification_deliveries BEFORE
//      sending; a duplicate claim is suppressed, not re-sent.
//   5. Send to active fm_push_tokens rows. Provider invalid-token
//      responses deactivate the token. Logs contain ids and status only,
//      never tokens or secrets.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import {
  assertNoSecretKeys,
  buildFriendMatchPushPayload,
  shouldSuppressForForeground,
} from "../_shared/friend-match-push-payload.mjs";

const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function json(body: unknown, status: number): Response {
  return new Response(JSON.stringify(body), { status, headers });
}

function jwtRole(authorization: string): string | null {
  const token = authorization.replace(/^Bearer\s+/i, "");
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  try {
    const payload = JSON.parse(atob(parts[1].replace(/-/g, "+").replace(/_/g, "/")));
    return typeof payload.role === "string" ? payload.role : null;
  } catch {
    return null;
  }
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers });
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);

  const authorization = req.headers.get("Authorization");
  if (!authorization) return json({ error: "unauthorized" }, 401);
  // The gateway (verify_jwt = true) validates the signature; this check
  // keeps the dispatcher server-only even if it is called directly.
  if (jwtRole(authorization) !== "service_role") return json({ error: "unauthorized" }, 401);

  const url = Deno.env.get("SUPABASE_URL");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !service) return json({ error: "server_misconfigured" }, 503);

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return json({ error: "invalid_request" }, 400);
  }
  if (!body || typeof body !== "object" || Array.isArray(body)) {
    return json({ error: "invalid_request" }, 400);
  }
  try {
    assertNoSecretKeys(body);
  } catch {
    return json({ error: "invalid_request" }, 400);
  }

  // Required dispatch fields. foreground_entity_id is the only optional
  // field: the id of the entity the recipient is currently viewing.
  const {
    notification_id, recipient_id, type, entity_type, entity_id,
    state_transition, foreground_entity_id,
  } = body as Record<string, unknown>;
  if (
    typeof notification_id !== "string" || !UUID_RE.test(notification_id) ||
    typeof recipient_id !== "string" || !UUID_RE.test(recipient_id) ||
    typeof entity_id !== "string" || !UUID_RE.test(entity_id) ||
    typeof type !== "string" || typeof entity_type !== "string" ||
    typeof state_transition !== "string" ||
    (foreground_entity_id !== undefined && foreground_entity_id !== null &&
      (typeof foreground_entity_id !== "string" || !UUID_RE.test(foreground_entity_id)))
  ) {
    return json({ error: "invalid_request" }, 400);
  }

  let payload;
  try {
    payload = buildFriendMatchPushPayload({
      notification_id, recipient_id, type, entity_type, entity_id, state_transition,
    });
  } catch {
    // Unknown type/entity, bad ids, or a secret-bearing key in the request.
    return json({ error: "invalid_request" }, 400);
  }

  // No provider configured yet (contract section 9: no push vendor is
  // selected). Do not claim the dedupe_key, so the notification stays
  // retryable once credentials are supplied.
  const providerKey = Deno.env.get("FCM_LEGACY_SERVER_KEY") ?? Deno.env.get("FCM_ACCESS_TOKEN");
  if (!providerKey) return json({ error: "push_provider_not_configured" }, 503);

  const admin = createClient(url, service, { auth: { persistSession: false } });

  // Foreground suppression happens before claiming is irrelevant: a
  // suppressed delivery still records the dedupe_key so retries for the
  // same transition do not send either.
  if (shouldSuppressForForeground(entity_id, typeof foreground_entity_id === "string" ? foreground_entity_id : null)) {
    const { data: claimed, error } = await admin.rpc("fm_claim_notification", {
      p_recipient_id: recipient_id,
      p_notification_id: notification_id,
      p_dedupe_key: payload.dedupe_key,
      p_type: type,
      p_entity_type: entity_type,
      p_entity_id: entity_id,
      p_deep_link: payload.deep_link,
    });
    if (error) return json({ error: "dispatch_failed" }, 503);
    if (claimed === true) {
      await admin.from("fm_notification_deliveries").update({ status: "SUPPRESSED_FOREGROUND" })
        .eq("dedupe_key", payload.dedupe_key);
    }
    // A duplicate claim for an already-recorded transition stays as-is:
    // never rewrite a SENT delivery to SUPPRESSED_FOREGROUND on retry.
    return json({ dispatched: false, reason: "foreground_suppressed", dedupe_key: payload.dedupe_key }, 200);
  }

  const { data: claimed, error: claimError } = await admin.rpc("fm_claim_notification", {
    p_recipient_id: recipient_id,
    p_notification_id: notification_id,
    p_dedupe_key: payload.dedupe_key,
    p_type: type,
    p_entity_type: entity_type,
    p_entity_id: entity_id,
    p_deep_link: payload.deep_link,
  });
  if (claimError) return json({ error: "dispatch_failed" }, 503);
  if (claimed !== true) {
    return json({ dispatched: false, reason: "duplicate", dedupe_key: payload.dedupe_key }, 200);
  }

  // Active Friend Match tokens first; fall back to the canonical
  // public.push_tokens store (Agent 2's 0001) when no fm_push_tokens
  // rows exist for the recipient.
  let tokens: Array<{ token: string }> | null = null;
  const fmResult = await admin
    .from("fm_push_tokens")
    .select("token")
    .eq("user_id", recipient_id)
    .eq("is_active", true);
  if (!fmResult.error && fmResult.data?.length) {
    tokens = fmResult.data as Array<{ token: string }>;
  } else {
    const canonical = await admin
      .from("push_tokens")
      .select("token")
      .eq("user_id", recipient_id);
    if (!canonical.error && canonical.data?.length) {
      tokens = canonical.data as Array<{ token: string }>;
    }
  }
  if (!tokens?.length) {
    await admin.from("fm_notification_deliveries").update({ status: "FAILED" })
      .eq("dedupe_key", payload.dedupe_key);
    return json({ dispatched: false, reason: "no_active_tokens" }, 200);
  }

  let sent = 0;
  for (const row of tokens as Array<{ token: string }>) {
    const response = await fetch("https://fcm.googleapis.com/fcm/send", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `key=${providerKey}`,
      },
      body: JSON.stringify({
        to: row.token,
        notification: { title: payload.title, body: payload.body },
        data: {
          notification_id: payload.notification_id,
          dedupe_key: payload.dedupe_key,
          type: payload.type,
          entity_type: payload.entity_type,
          entity_id: payload.entity_id,
          deep_link: payload.deep_link,
        },
      }),
    });
    if (response.status === 404 || response.status === 410) {
      // Provider says the token is invalid: deactivate it in both
      // stores, never retry.
      await admin.from("fm_push_tokens")
        .update({ is_active: false, deactivated_at: new Date().toISOString() })
        .eq("token", row.token);
      await admin.from("push_tokens").delete().eq("token", row.token);
      continue;
    }
    if (!response.ok) {
      await admin.from("fm_notification_deliveries").update({ status: "FAILED" })
        .eq("dedupe_key", payload.dedupe_key);
      return json({ error: "dispatch_failed" }, 503);
    }
    sent += 1;
  }

  await admin.from("fm_notification_deliveries")
    .update({ status: "SENT", sent_at: new Date().toISOString() })
    .eq("dedupe_key", payload.dedupe_key);
  // Ids and status only -- never tokens or payload secrets in logs.
  console.log(`friend-match-notifications sent=${sent} dedupe_key=${payload.dedupe_key}`);
  return json({ dispatched: sent > 0, dedupe_key: payload.dedupe_key }, 200);
});
