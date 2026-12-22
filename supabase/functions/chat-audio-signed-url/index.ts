// Authenticated, short-lived read URL issuer for the private chat-audio bucket.
// Deploy with verify_jwt=true. Never return public URLs or accept a caller-supplied
// conversation id as proof of access: membership is checked against the DB.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Content-Type": "application/json" };
Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return new Response(JSON.stringify({ error: "method_not_allowed" }), { status: 405, headers: cors });
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const authorization = req.headers.get("Authorization");
  if (!url || !anon || !service || !authorization) return new Response(JSON.stringify({ error: "unauthorized" }), { status: 401, headers: cors });
  const caller = createClient(url, anon, { global: { headers: { Authorization: authorization } }, auth: { persistSession: false } });
  const { data: { user }, error: authError } = await caller.auth.getUser();
  if (authError || !user) return new Response(JSON.stringify({ error: "unauthorized" }), { status: 401, headers: cors });
  let body: { path?: unknown };
  try { body = await req.json(); } catch { return new Response(JSON.stringify({ error: "invalid_request" }), { status: 400, headers: cors }); }
  if (typeof body.path !== "string" || body.path.length > 512 || body.path.startsWith("/") || body.path.includes("..")) {
    return new Response(JSON.stringify({ error: "invalid_path" }), { status: 400, headers: cors });
  }
  const [conversationId, objectName, ...extra] = body.path.split("/");
  if (!conversationId || !objectName || extra.length) return new Response(JSON.stringify({ error: "invalid_path" }), { status: 400, headers: cors });
  const admin = createClient(url, service, { auth: { persistSession: false } });
  const { data: conversation, error: membershipError } = await admin.from("conversations").select("id").eq("id", conversationId).or(`user_a.eq.${user.id},user_b.eq.${user.id}`).maybeSingle();
  if (membershipError || !conversation) return new Response(JSON.stringify({ error: "not_found" }), { status: 404, headers: cors });
  const { data, error } = await admin.storage.from("chat-audio").createSignedUrl(body.path, 60);
  if (error || !data?.signedUrl) return new Response(JSON.stringify({ error: "not_found" }), { status: 404, headers: cors });
  return new Response(JSON.stringify({ signedUrl: data.signedUrl, expiresIn: 60 }), { status: 200, headers: cors });
});
