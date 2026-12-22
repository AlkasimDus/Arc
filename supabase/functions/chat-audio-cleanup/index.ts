// Safely remove an uploaded voice object only when its matching message row
// definitely did not commit. Deploy with verify_jwt=true.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Content-Type": "application/json" };
const keyPattern = /^([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\.m4a$/i;
Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers });
  if (req.method !== "POST") return new Response(JSON.stringify({ error: "method_not_allowed" }), { status: 405, headers });
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const authorization = req.headers.get("Authorization");
  if (!url || !anon || !service || !authorization) return new Response(JSON.stringify({ error: "unauthorized" }), { status: 401, headers });
  const userClient = createClient(url, anon, { global: { headers: { Authorization: authorization } }, auth: { persistSession: false } });
  const { data: { user }, error: authError } = await userClient.auth.getUser();
  if (authError || !user) return new Response(JSON.stringify({ error: "unauthorized" }), { status: 401, headers });
  let path: unknown;
  try { path = (await req.json()).path; } catch { return new Response(JSON.stringify({ error: "invalid_request" }), { status: 400, headers }); }
  if (typeof path !== "string" || path.length > 100 || path.includes("..")) return new Response(JSON.stringify({ error: "invalid_key" }), { status: 400, headers });
  const match = keyPattern.exec(path);
  if (!match) return new Response(JSON.stringify({ error: "invalid_key" }), { status: 400, headers });
  const { data: authorized, error: authorizationError } = await userClient.rpc(
    "authorize_uncommitted_chat_audio_cleanup",
    { p_object_key: path },
  );
  if (authorizationError || authorized !== true) {
    return new Response(JSON.stringify({ error: "not_authorized_or_already_committed" }), { status: 409, headers });
  }
  const admin = createClient(url, service, { auth: { persistSession: false } });
  const { error } = await admin.storage.from("chat-audio").remove([path]);
  if (error) return new Response(JSON.stringify({ error: "cleanup_failed" }), { status: 503, headers });
  return new Response(JSON.stringify({ cleaned: true }), { status: 200, headers });
});
