package com.arc.app.feature.home.data

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure mapping tests for the six `home_*` RPC payloads (ARC-49 envelope).
 * No Android runtime needed.
 */
class HomeRpcDecodersTest {

    private fun envelope(dataJson: String): String = """{"ok":true,"data":$dataJson}"""

    @Test
    fun `summary maps profile and counts`() {
        val body = envelope(
            """{"profile":{"user_id":"u1","display_name":"Alex","username":"alex","avatar_url":"https://x/a.png","platform":"ps5","region":"eu-west"},"unread_notifications":2,"unread_chat":3,"active_session_count":1,"series_played":10,"series_won":6}""",
        )
        val summary = decodeHomeUserSummary(body)
        assertEquals("u1", summary.profile.userId)
        assertEquals("Alex", summary.profile.displayName)
        assertEquals("ps5", summary.profile.platform)
        assertEquals(3, summary.unreadChat)
        assertEquals(6, summary.seriesWon)
    }

    @Test
    fun `resume card is null when data is null`() {
        assertNull(decodeHomeResumeCard("""{"ok":true,"data":null}"""))
    }

    @Test
    fun `resume card maps opponent and scores`() {
        val body = envelope(
            """{"session_id":"s1","status":"ready","role":"HOST","platform":"ps5","series_format":"BO3","team_type":"1v1","current_game_no":2,"max_games":3,"host_series_wins":1,"joiner_series_wins":0,"expires_at":"2026-12-24T10:00:00Z","opponent":{"user_id":"u2","display_name":"Ninja","username":"ninja","avatar_url":null}}""",
        )
        val card = decodeHomeResumeCard(body)
        assertEquals("s1", card?.sessionId)
        assertEquals("HOST", card?.role)
        assertEquals(2, card?.currentGameNo)
        assertEquals("Ninja", card?.opponent?.displayName)
    }

    @Test
    fun `room highlights drop the caller's own listing and never surface secrets`() {
        val body = envelope(
            """[
              {"listing_id":"l1","host":{"user_id":"me","display_name":"Me","username":"me","avatar_url":null},"platform":"ps5","series_format":"BO3","team_type":"1v1","region":"eu","language":"en","match_length_minutes":15,"expires_at":"2026-12-24T10:00:00Z","created_at":"2026-12-24T09:00:00Z","room_code":"SECRET","password":"hunter2"},
              {"listing_id":"l2","host":{"user_id":"u2","display_name":"Ninja","username":"ninja","avatar_url":null},"platform":"xb1","series_format":"BO1","team_type":"1v1","region":"us","language":"en","match_length_minutes":10,"expires_at":"2026-12-24T11:00:00Z","created_at":"2026-12-24T08:00:00Z"}
            ]""",
        )
        val highlights = decodeHomeRoomHighlights(body, callerId = "me")
        assertEquals(1, highlights.size)
        assertEquals("l2", highlights.first().listingId)
        assertEquals("Ninja", highlights.first().host.displayName)
        // Secret fields are never mapped (no code/password field exists on the model).
        assertFalse(highlights.first().toString().contains("SECRET"))
    }

    @Test
    fun `featured tournaments map prize and registration flag`() {
        val body = envelope(
            """[{"tournament_id":"t1","name":"SEF eFootball Championship 2026","description":"128 teams","organizer":"SEF","format":"single_elimination","max_participants":128,"starts_at":"2026-12-30T18:00:00Z","prize_pool":5000,"status":"open","registration_open":true,"participant_count":64,"created_at":"2026-12-24T09:00:00Z"}]""",
        )
        val featured = decodeHomeFeaturedTournaments(body)
        assertEquals(1, featured.size)
        assertEquals("SEF eFootball Championship 2026", featured.first().name)
        assertTrue(featured.first().registrationOpen)
        assertEquals("\$5000", featured.first().prizeLabel)
    }

    @Test
    fun `live now maps scores and minute`() {
        val body = envelope(
            """[{"match_id":"m1","tournament_id":"t1","round":1,"position":1,"player_a":{"user_id":"a","display_name":"Rangers FC","username":"rangers","avatar_url":null},"player_b":{"user_id":"b","display_name":"United FC","username":"united","avatar_url":null},"score_a":1,"score_b":0,"minute":32,"status":"ready","created_at":"2026-12-24T09:30:00Z"}]""",
        )
        val live = decodeHomeLiveNow(body)
        assertEquals(1, live.size)
        assertEquals(1, live.first().scoreA)
        assertEquals(32, live.first().minute)
        assertTrue(live.first().isLive)
    }

    @Test
    fun `recent activity maps all three buckets`() {
        val body = envelope(
            """{
              "notifications":[{"notification_id":"n1","type":"match","title":"Match found","body":"You have an invite","read_at":null,"created_at":"2026-12-24T09:00:00Z"}],
              "friendlies":[{"match_id":"f1","opponent":{"user_id":"u2","display_name":"Ninja","username":"ninja","avatar_url":null},"status":"completed","result":"win","created_at":"2026-12-24T08:00:00Z"}],
              "sessions":[{"session_id":"s1","opponent":{"user_id":"u2","display_name":"Ninja","username":"ninja","avatar_url":null},"series_format":"BO3","status":"completed","host_series_wins":2,"joiner_series_wins":1,"completed_at":"2026-12-24T08:30:00Z"}]
            }""",
        )
        val activity = decodeHomeRecentActivity(body)
        assertEquals(1, activity.notifications.size)
        assertEquals("n1", activity.notifications.first().id)
        assertEquals(1, activity.friendlies.size)
        assertEquals("win", activity.friendlies.first().result)
        assertEquals(1, activity.sessions.size)
        assertEquals(2, activity.sessions.first().hostSeriesWins)
    }

    @Test
    fun `error envelope decodes to server error, not data`() {
        val decoded = decodeHomeEnvelope(
            """{"ok":false,"error":{"code":"NOT_AUTHENTICATED","message":"No session","retryable":true}}""",
        )
        assertTrue(decoded is HomeRpcDecoded.Error)
        val error = (decoded as HomeRpcDecoded.Error).error
        assertTrue(error is HomeRpcError.Server)
        val serverError = error as HomeRpcError.Server
        assertEquals("NOT_AUTHENTICATED", serverError.code)
        assertTrue(serverError.retryable)
    }

    @Test
    fun `decoders throw SerializationException on an error envelope`() {
        val thrown = runCatching {
            decodeHomeUserSummary(
                """{"ok":false,"error":{"code":"NOT_AUTHENTICATED","message":"No session","retryable":false}}""",
            )
        }.exceptionOrNull()
        assertTrue(thrown is SerializationException)
    }

    @Test
    fun `empty arrays decode to empty lists, never crash`() {
        assertTrue(decodeHomeRoomHighlights(envelope("[]"), callerId = null).isEmpty())
        assertTrue(decodeHomeFeaturedTournaments(envelope("[]")).isEmpty())
        assertTrue(decodeHomeLiveNow(envelope("[]")).isEmpty())
        val activity = decodeHomeRecentActivity(envelope("""{"notifications":[],"friendlies":[],"sessions":[]}"""))
        assertTrue(activity.notifications.isEmpty())
    }
}
