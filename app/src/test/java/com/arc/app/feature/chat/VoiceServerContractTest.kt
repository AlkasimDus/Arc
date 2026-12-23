package com.arc.app.feature.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ARC-15 — static production-contract regressions for the delete-for-everyone
 * lifecycle and the `chat-audio-signed-url` playback issuer.
 *
 * These tests read the checked-in migration + edge function sources and pin
 * the authorization/cleanup properties the client relies on: owner-only
 * deletion with durable tombstones, authenticated-only grants, canonical
 * voice object keys, member/owner scoped storage policies, and short-lived
 * authenticated playback URLs. No backend, deployment, or production mutation
 * is required or claimed.
 */
class VoiceServerContractTest {

    private fun repoFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            val candidate = File(dir, relative)
            if (candidate.isFile) return candidate
            dir = dir.parentFile
        }
        error("Repository file not found walking up from working dir: $relative")
    }

    private val deletionSql: String =
        repoFile("supabase/migrations/20261219000001_006_delete_own_chat_messages.sql").readText()

    private val signedUrlSource: String =
        repoFile("supabase/functions/chat-audio-signed-url/index.ts").readText()

    @Test
    fun `delete-for-everyone is owner-only definer and tombstones before deleting`() {
        assertTrue(
            deletionSql.contains("FUNCTION public.delete_own_message_for_everyone(p_message_id uuid)"),
        )
        assertTrue(deletionSql.contains("SECURITY DEFINER"))
        // Owner-only: the row must be sent by the caller and in their conversation.
        assertTrue(deletionSql.contains("m.sender_id = v_actor"))
        assertTrue(deletionSql.contains("c.user_a = v_actor OR c.user_b = v_actor"))
        // Durable tombstone written before the row disappears (idempotent re-call
        // returns the prior tombstone instead of resurrecting/double-deleting).
        assertTrue(deletionSql.contains("INSERT INTO public.chat_message_deletions"))
        val tombstoneIndex = deletionSql.indexOf("INSERT INTO public.chat_message_deletions")
        val deleteIndex = deletionSql.indexOf("DELETE FROM public.messages WHERE id = v_message.id")
        assertTrue(tombstoneIndex in 0 until deleteIndex)
        assertTrue(deletionSql.contains("message_not_found_or_not_owned"))
        // Voice object key must be exactly <conversation>/<message>.m4a.
        assertTrue(
            deletionSql.contains(
                "object_key = (conversation_id::text || '/' || message_id::text || '.m4a')",
            ),
        )
        // Conversation preview stays consistent after the delete.
        assertTrue(deletionSql.contains("SET last_message_at ="))
    }

    @Test
    fun `deletion table and functions are revoked from public and anon only granted to authenticated`() {
        assertTrue(deletionSql.contains("ALTER TABLE public.chat_message_deletions ENABLE ROW LEVEL SECURITY"))
        assertTrue(
            deletionSql.contains(
                "REVOKE ALL ON TABLE public.chat_message_deletions FROM PUBLIC, anon, authenticated",
            ),
        )
        // Every GRANT in the migration targets exactly the authenticated role —
        // no anon/PUBLIC execution or table access is introduced.
        val grants = Regex("GRANT\\s+[^;]+;", RegexOption.IGNORE_CASE)
            .findAll(deletionSql)
            .map { it.value }
            .toList()
        assertTrue("expected grants in migration", grants.isNotEmpty())
        grants.forEach { grant ->
            assertTrue("grant must be authenticated-only: $grant", grant.contains("TO authenticated"))
            assertFalse("grant must not reach anon: $grant", grant.contains("anon"))
            assertFalse("grant must not reach PUBLIC: $grant", grant.contains("PUBLIC"))
        }
        // The general DELETE surface is never granted to clients: the function
        // is SECURITY DEFINER and the table itself is revoked from everyone.
        assertFalse(
            Regex("GRANT\\s+DELETE[^;]+;", RegexOption.IGNORE_CASE).containsMatchIn(deletionSql),
        )
    }

    @Test
    fun `voice object cleanup is durable and storage access is member and owner scoped`() {
        // Durable object cleanup loop: pending listing + completion marker once
        // the storage object is actually gone.
        assertTrue(deletionSql.contains("FUNCTION public.pending_chat_audio_deletions()"))
        assertTrue(deletionSql.contains("FUNCTION public.complete_chat_audio_deletion(p_message_id uuid)"))
        assertTrue(deletionSql.contains("SET object_key = NULL"))
        // Upload authorization: canonical UUID key + conversation membership +
        // tombstoned keys can never be re-uploaded (no resurrection).
        assertTrue(deletionSql.contains("FUNCTION public.authorize_chat_audio_upload(p_object_key text)"))
        assertTrue(deletionSql.contains("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
        val uploadAuthz = deletionSql.substringAfter("FUNCTION public.authorize_chat_audio_upload")
            .substringBefore("REVOKE ALL ON FUNCTION public.authorize_chat_audio_upload")
        assertTrue(uploadAuthz.contains("chat_message_deletions"))
        assertTrue(uploadAuthz.contains("c.user_a = auth.uid() OR c.user_b = auth.uid()"))
        // Storage policies: member read, self write, owner delete gated by the
        // tombstone-aware authorizers — bucket stays private.
        assertTrue(deletionSql.contains("\"chat_audio_read_member\" ON storage.objects"))
        assertTrue(deletionSql.contains("\"chat_audio_delete_owner\" ON storage.objects"))
        assertTrue(deletionSql.contains("public.authorize_chat_audio_delete(name)"))
        assertTrue(deletionSql.contains("\"chat_audio_write_self\" ON storage.objects"))
        assertTrue(deletionSql.contains("public.authorize_chat_audio_upload(name)"))
        assertTrue(deletionSql.contains("owner = auth.uid()"))
        // Delete-for-everyone only exposes the caller's own tombstones.
        assertTrue(deletionSql.contains("d.deleted_by = auth.uid()"))
    }

    @Test
    fun `chat-audio-signed-url issues only authenticated60 second urls`() {
        assertTrue(signedUrlSource.contains("createSignedUrl(body.path, 60)"))
        assertTrue(signedUrlSource.contains("expiresIn: 60"))
        // Membership is checked against the DB with the caller's JWT before any
        // URL is minted; the service role never trusts a caller-supplied path.
        assertTrue(signedUrlSource.contains("user_a.eq.\${user.id}"))
        assertTrue(signedUrlSource.contains("auth.getUser()"))
        // Deployed behind verify_jwt and never a public URL.
        assertTrue(signedUrlSource.contains("verify_jwt=true"))
        assertFalse(signedUrlSource.contains("getPublicUrl"))
    }

    @Test
    fun `migration pins the same canonical key the client uploads`() {
        // The client uploads <conversation_id>/<message_id>.m4a (asserted in
        // VoiceEndToEndRegressionTest); the migration's authorizers must agree
        // byte-for-byte so authorized uploads are never rejected as foreign.
        val canonical = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.]m4a"
        assertTrue(deletionSql.contains(canonical))
        assertTrue(
            deletionSql.contains("conversation_id::text || '/' || message_id::text || '.m4a'"),
        )
        // The tombstone CHECK and the upload authorizer share the same key
        // shape the client uploads (see VoiceEndToEndRegressionTest).
        val tombstoneCheck = deletionSql.substringAfter("chat_message_deletions_object_key_check")
            .substringBefore(");")
        assertTrue(tombstoneCheck.contains(".m4a"))
        assertTrue(tombstoneCheck.contains("conversation_id"))
    }
}
