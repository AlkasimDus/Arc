package com.arc.app.feature.chat.data

import com.arc.app.feature.chat.voice.VoiceObjectReadException
import com.arc.app.feature.chat.voice.VoiceObjectReadFailure
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseSignedVoiceObjectReaderTest {
    private val endpoint = "https://project.example/functions/v1/chat-audio-signed-url"
    private val key = "11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222.m4a"

    @Test fun requestsSignedUrlWithJwtThenFetchesReturnedUrl() = runBlocking {
        val seen = mutableListOf<Pair<String, String?>>()
        val client = HttpClient(MockEngine { request ->
            seen += request.url.toString() to request.headers[HttpHeaders.Authorization]
            if (request.url.encodedPath.endsWith("chat-audio-signed-url")) {
                assertEquals(HttpMethod.Post, request.method)
                assertEquals("Bearer user-jwt", request.headers[HttpHeaders.Authorization])
                assertEquals("anon-key", request.headers["apikey"])
                respond("""{"signedUrl":"https://storage.example/signed/object?token=abc"}""", HttpStatusCode.OK)
            } else {
                assertEquals("https://storage.example/signed/object?token=abc", request.url.toString())
                respond(byteArrayOf(1, 2, 3), HttpStatusCode.OK)
            }
        })
        try {
            val reader = SupabaseSignedVoiceObjectReader({ "user-jwt" }, client, "https://project.example", "anon-key")
            assertArrayEquals(byteArrayOf(1, 2, 3), reader.download(key))
            assertEquals(2, seen.size)
        } finally { client.close() }
    }

    @Test fun expiredSignedUrlIsRefreshedExactlyOnce() = runBlocking {
        var signedUrlRequests = 0
        var downloads = 0
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("chat-audio-signed-url")) {
                signedUrlRequests++
                val token = if (signedUrlRequests == 1) "old" else "fresh"
                respond("""{"signedUrl":"https://storage.example/$token"}""", HttpStatusCode.OK)
            } else {
                downloads++
                if (downloads == 1) respond("expired", HttpStatusCode.Gone)
                else respond(byteArrayOf(9), HttpStatusCode.OK)
            }
        })
        try {
            val reader = SupabaseSignedVoiceObjectReader({ "jwt" }, client, "https://project.example", "anon")
            assertArrayEquals(byteArrayOf(9), reader.download(key))
            assertEquals(2, signedUrlRequests)
            assertEquals(2, downloads)
        } finally { client.close() }
    }

    @Test fun createUrlUnauthorizedAndMissingObjectKeepDistinctReasons() = runBlocking {
        suspend fun failure(status: HttpStatusCode): VoiceObjectReadException {
            val client = HttpClient(MockEngine {
                respond("{}", status)
            })
            try {
                return SupabaseSignedVoiceObjectReader({ "jwt" }, client, "https://project.example", "anon")
                    .download(key).let { error("expected failure") }
            } catch (e: VoiceObjectReadException) {
                return e
            } finally { client.close() }
        }
        assertEquals(VoiceObjectReadFailure.UNAUTHENTICATED, failure(HttpStatusCode.Unauthorized).reason)
        assertEquals(VoiceObjectReadFailure.NOT_FOUND, failure(HttpStatusCode.NotFound).reason)
    }

    @Test fun missingSessionDoesNotSendAnUnauthenticatedRequest() = runBlocking {
        var sent = false
        val client = HttpClient(MockEngine { sent = true; respond("{}", HttpStatusCode.OK) })
        try {
            val error = try {
                SupabaseSignedVoiceObjectReader({ null }, client, "https://project.example", "anon").download(key)
                error("expected unauthenticated")
            } catch (e: VoiceObjectReadException) { e }
            assertEquals(VoiceObjectReadFailure.UNAUTHENTICATED, error.reason)
            assertTrue(!sent)
        } finally { client.close() }
    }
}
