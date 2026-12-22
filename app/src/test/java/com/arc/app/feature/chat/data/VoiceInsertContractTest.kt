package com.arc.app.feature.chat.data

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.domain.VoiceAudio
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceInsertContractTest {
    private val insert = VoiceMessageInsert(
        id = "22222222-2222-4222-8222-222222222222",
        conversationId = "11111111-1111-4111-8111-111111111111",
        senderId = "33333333-3333-4333-8333-333333333333",
        audio = VoiceAudio(
            url = "11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222.m4a",
            durationMs = 1_500,
            peaks = listOf(0, 500, 1_000),
        ),
    )

    @Test
    fun `voice insert serializes a null body and the exact audio columns`() {
        val payload = Json.encodeToJsonElement(VoiceMessageInsertRow.serializer(), insert.toInsertRow()).jsonObject

        assertEquals(JsonPrimitive(insert.id), payload["id"])
        assertEquals(JsonPrimitive(insert.conversationId), payload["conversation_id"])
        assertEquals(JsonPrimitive(insert.senderId), payload["sender_id"])
        assertEquals(JsonNull, payload["body"])
        assertEquals(JsonPrimitive(insert.audio.url), payload["audio_url"])
        assertEquals(JsonPrimitive(insert.audio.durationMs), payload["audio_duration_ms"])
        assertEquals(
            JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(500), JsonPrimitive(1_000))),
            payload["audio_peaks"],
        )
    }

    @Test
    fun `duplicate insert fetch returns success only when an existing row is found`() = runTest {
        val exactRow = Message(
            id = insert.id,
            conversationId = insert.conversationId,
            senderId = insert.senderId,
            body = null,
            createdAt = 100L,
            status = MessageStatus.SENT,
            audio = insert.audio,
        )

        assertEquals(AppResult.Success(exactRow), reconcileVoiceInsertConflict { AppResult.Success(exactRow) })
        assertEquals(
            AppResult.Failure(AppError.Http(409)),
            reconcileVoiceInsertConflict { AppResult.Failure(AppError.Unknown) },
        )
        assertEquals(
            AppResult.Failure(AppError.Network),
            reconcileVoiceInsertConflict { AppResult.Failure(AppError.Network) },
        )
    }
}
