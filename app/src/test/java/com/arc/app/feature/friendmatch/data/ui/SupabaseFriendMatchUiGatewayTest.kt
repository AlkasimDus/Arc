package com.arc.app.feature.friendmatch.data.ui

import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.FriendMatchGatewayResult
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRequest
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.MatchRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.common.PlatformUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import com.arc.app.feature.friendmatch.ui.createroom.CreateListingInput
import com.arc.app.feature.friendmatch.ui.requests.MatchRequestDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SupabaseFriendMatchUiGatewayTest {

    @Test
    fun `browse history and stats requests use the RPCs actually defined by the contract`() {
        val filters = FriendMatchFilters(
            seriesFormat = SeriesFormatUi.BO3,
            teamType = TeamTypeUi.AUTHENTIC_TEAM,
            region = "west",
            language = "en",
        )
        val rooms = friendMatchRpcCallFor(FriendMatchRequest.ListRooms(filters, "rooms-cursor"))!!
        assertEquals("fm_list_rooms", rooms.function)
        assertEquals("EFOOTBALL_ANDROID", rooms.parameters.getValue("p_platform").jsonPrimitive.content)
        assertEquals("BO3", rooms.parameters.getValue("p_series_format").jsonPrimitive.content)
        assertEquals("AUTHENTIC_TEAM", rooms.parameters.getValue("p_team_type").jsonPrimitive.content)
        assertEquals("rooms-cursor", rooms.parameters.getValue("p_cursor").jsonPrimitive.content)
        assertEquals(20, rooms.parameters.getValue("p_limit").jsonPrimitive.int)

        val requests = friendMatchRpcCallFor(FriendMatchRequest.ListRequests(filters, null))!!
        assertEquals("fm_list_requests", requests.function)
        assertEquals("west", requests.parameters.getValue("p_region").jsonPrimitive.content)
        assertEquals(JsonNull, requests.parameters.getValue("p_cursor"))

        val history = friendMatchRpcCallFor(FriendMatchRequest.GetMyHistory(cursor = "history-cursor"))!!
        assertEquals("fm_get_my_history", history.function)
        assertEquals("history-cursor", history.parameters.getValue("p_cursor").jsonPrimitive.content)

        val stats = friendMatchRpcCallFor(FriendMatchRequest.GetMyStats)!!
        assertEquals("fm_get_my_stats", stats.function)
        assertTrue(stats.parameters.isEmpty())
    }

    @Test
    fun `create and join requests carry the matching RPC parameter DTOs`() {
        val rules = MatchRulesUi(matchLengthMinutes = 15, extraTime = true, penalties = false, maxSubstitutions = 4)
        val listingInput = CreateListingInput(
            platform = PlatformUi.EFOOTBALL_ANDROID,
            seriesFormat = SeriesFormatUi.BO5,
            teamType = TeamTypeUi.DREAM_TEAM,
            region = "lagos",
            language = "en",
            rules = rules,
            ttlMinutes = 30,
            roomCode = "00123456",
            roomPassword = "passphrase",
            idempotencyKey = "00000000-0000-0000-0000-000000000001",
        )
        val create = friendMatchRpcCallFor(FriendMatchRequest.CreateListing(listingInput))!!
        assertEquals("fm_create_listing", create.function)
        assertEquals(30, create.parameters.getValue("p_ttl_minutes").jsonPrimitive.int)
        assertEquals("00123456", create.parameters.getValue("p_room_code").jsonPrimitive.content)
        assertEquals("passphrase", create.parameters.getValue("p_room_password").jsonPrimitive.content)
        val wireRules = create.parameters.getValue("p_rules").jsonObject
        assertEquals(15, wireRules.getValue("match_length_minutes").jsonPrimitive.int)
        assertEquals(true, wireRules.getValue("extra_time").jsonPrimitive.boolean)
        assertEquals(4, wireRules.getValue("max_substitutions").jsonPrimitive.int)

        val join = friendMatchRpcCallFor(
            FriendMatchRequest.JoinListing(
                listingId = "listing-1",
                platform = PlatformUi.EFOOTBALL_ANDROID,
                idempotencyKey = "00000000-0000-0000-0000-000000000002",
            ),
        )!!
        assertEquals("fm_join_listing", join.function)
        assertEquals("listing-1", join.parameters.getValue("p_listing_id").jsonPrimitive.content)
        assertEquals("00000000-0000-0000-0000-000000000002", join.parameters.getValue("p_idempotency_key").jsonPrimitive.content)

        val createRequest = friendMatchRpcCallFor(
            FriendMatchRequest.CreateRequest(
                draft = MatchRequestDraft(seriesFormat = SeriesFormatUi.BO3, ttlMinutes = 15, rules = rules),
                idempotencyKey = "00000000-0000-0000-0000-000000000003",
            ),
        )!!
        assertEquals("fm_create_request", createRequest.function)
        assertEquals(15, createRequest.parameters.getValue("p_ttl_minutes").jsonPrimitive.int)
        assertEquals("BO3", createRequest.parameters.getValue("p_series_format").jsonPrimitive.content)

        val acceptRequest = friendMatchRpcCallFor(
            FriendMatchRequest.AcceptRequest("request-1", PlatformUi.EFOOTBALL_ANDROID, "accept-key"),
        )!!
        assertEquals("fm_accept_request", acceptRequest.function)
        assertEquals("request-1", acceptRequest.parameters.getValue("p_request_id").jsonPrimitive.content)
        val cancelRequest = friendMatchRpcCallFor(FriendMatchRequest.CancelRequest("request-1", "cancel-key"))!!
        assertEquals("fm_cancel_request", cancelRequest.function)
    }

    @Test
    fun `listing and session responses decode into the UI contract DTOs`() {
        val listRequest = FriendMatchRequest.ListRooms(FriendMatchFilters(), null)
        val pageResult = decodeFriendMatchRpcResponse(
            listRequest,
            """{"ok":true,"data":{"items":[${listingJson()}],"next_cursor":"next"}}""",
        )
        assertTrue(pageResult is FriendMatchGatewayResult.Success)
        val page = (pageResult as FriendMatchGatewayResult.Success<*>).value as PageUi<*>
        val listing = page.items.single() as RoomListingCardUi
        assertEquals("listing-1", listing.listingId)
        assertEquals("Host", listing.host.displayName)
        assertEquals(900, listing.ttlSeconds)
        assertEquals("next", page.nextCursor)

        val requestsResult = decodeFriendMatchRpcResponse(
            FriendMatchRequest.ListRequests(FriendMatchFilters(), null),
            """{"ok":true,"data":{"items":[${requestJson()}],"next_cursor":null}}""",
        )
        assertTrue(requestsResult is FriendMatchGatewayResult.Success)
        val requestsPage = (requestsResult as FriendMatchGatewayResult.Success<*>).value as PageUi<*>
        val requestCard = requestsPage.items.single() as MatchRequestCardUi
        assertEquals("request-1", requestCard.requestId)
        assertEquals("Requester", requestCard.requester.displayName)

        val createRequestResult = decodeFriendMatchRpcResponse(
            FriendMatchRequest.CreateRequest(
                MatchRequestDraft(),
                "00000000-0000-0000-0000-000000000005",
            ),
            """{"ok":true,"data":{"request":${requestJson()}}}""",
        )
        assertTrue(createRequestResult is FriendMatchGatewayResult.Success)
        assertEquals(
            "request-1",
            ((createRequestResult as FriendMatchGatewayResult.Success<*>).value as MatchRequestCardUi).requestId,
        )

        val createResult = decodeFriendMatchRpcResponse(
            FriendMatchRequest.CreateListing(createListingInput()),
            """{"ok":true,"data":{"listing":${listingJson()}}}""",
        )
        assertTrue(createResult is FriendMatchGatewayResult.Success)
        assertEquals("listing-1", ((createResult as FriendMatchGatewayResult.Success<*>).value as RoomListingCardUi).listingId)

        val joinResult = decodeFriendMatchRpcResponse(
            FriendMatchRequest.JoinListing("listing-1", PlatformUi.EFOOTBALL_ANDROID, "join-key"),
            """{"ok":true,"data":{"session":${sessionJson()}}}""",
        )
        assertTrue(joinResult is FriendMatchGatewayResult.Success)
        val session = (joinResult as FriendMatchGatewayResult.Success<*>).value as com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
        assertEquals("session-1", session.sessionId)
        assertEquals("Host", session.host.displayName)
        assertEquals("Guest", session.joiner.displayName)
    }

    @Test
    fun `history and stats use matching response DTOs and server error codes`() {
        val history = decodeFriendMatchRpcResponse(
            FriendMatchRequest.GetMyHistory(cursor = null),
            """{"ok":true,"data":{"items":[{"session_id":"session-1","opponent":{"user_id":"opponent-1","display_name":"Opponent"},"my_role":"HOST","platform":"EFOOTBALL_ANDROID","series_format":"SINGLE","team_type":"DREAM_TEAM","status":"COMPLETED","series_result":"WIN","host_series_wins":1,"joiner_series_wins":0,"games":[{"game_no":1,"host_score":2,"joiner_score":0}],"completed_at":"2026-12-18T12:00:00Z"}],"next_cursor":null,"games":[]}}""",
        )
        assertTrue(history is FriendMatchGatewayResult.Success)
        val historyPage = (history as FriendMatchGatewayResult.Success<*>).value as PageUi<*>
        val match = historyPage.items.single() as com.arc.app.feature.friendmatch.ui.common.MatchHistoryItemUi
        assertEquals("Opponent", match.opponent.displayName)
        assertEquals("WIN", match.seriesResult?.wire)
        assertEquals(2, match.games.single().hostScore)

        val stats = decodeFriendMatchRpcResponse(
            FriendMatchRequest.GetMyStats,
            """{"ok":true,"data":{"series":{"wins":3,"losses":1,"draws":0,"win_rate":0.75},"games":{"wins":5,"losses":2,"draws":1,"goals_for":12,"goals_against":8,"win_rate":0.7142857},"current_streak":2,"best_win_streak":3,"by_format":{"BO3":{"series":{"wins":2,"losses":0,"draws":0,"win_rate":1.0},"games":{"wins":4,"losses":1,"draws":1,"goals_for":8,"goals_against":3,"win_rate":0.8}}},"by_team_type":{}}}""",
        )
        assertTrue(stats is FriendMatchGatewayResult.Success)
        val playerStats = (stats as FriendMatchGatewayResult.Success<*>).value as com.arc.app.feature.friendmatch.ui.common.PlayerStatsUi
        assertEquals(3, playerStats.series.wins)
        assertEquals(2, playerStats.currentStreak)
        assertEquals(2, playerStats.byFormat.getValue("BO3").series.wins)

        val error = decodeFriendMatchRpcResponse(
            FriendMatchRequest.JoinListing("listing-1", PlatformUi.EFOOTBALL_ANDROID, "join-key"),
            """{"ok":false,"error":{"code":"ROOM_FULL","message":"room full"}}""",
        )
        assertTrue(error is FriendMatchGatewayResult.Failure)
        val failure = (error as FriendMatchGatewayResult.Failure).failure
        assertTrue(failure is FriendMatchFailure.Rpc)
        assertEquals(FriendMatchErrorCode.ROOM_FULL, (failure as FriendMatchFailure.Rpc).error.code)
    }

    private fun createListingInput() = CreateListingInput(
        platform = PlatformUi.EFOOTBALL_ANDROID,
        seriesFormat = SeriesFormatUi.SINGLE,
        teamType = TeamTypeUi.DREAM_TEAM,
        region = null,
        language = null,
        rules = MatchRulesUi(),
        ttlMinutes = 15,
        roomCode = null,
        roomPassword = null,
        idempotencyKey = "00000000-0000-0000-0000-000000000004",
    )

    private fun listingJson() =
        """{"listing_id":"listing-1","host":{"user_id":"host-1","display_name":"Host","avatar_url":null,"region":"lagos","language":null},"platform":"EFOOTBALL_ANDROID","series_format":"SINGLE","team_type":"DREAM_TEAM","rules":{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5},"region":"lagos","language":"en","status":"OPEN","created_at":"2026-12-18T12:00:00Z","expires_at":"2026-12-18T12:15:00Z","ttl_seconds":900}"""

    private fun requestJson() =
        """{"request_id":"request-1","requester":{"user_id":"requester-1","display_name":"Requester","avatar_url":null,"region":"lagos","language":null},"platform":"EFOOTBALL_ANDROID","series_format":"BO3","team_type":"DREAM_TEAM","rules":{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5},"region":"lagos","language":"en","status":"OPEN","created_at":"2026-12-18T12:00:00Z","expires_at":"2026-12-18T12:15:00Z"}"""

    private fun sessionJson() =
        """{"session_id":"session-1","listing_id":"listing-1","request_id":null,"host":{"user_id":"host-1","display_name":"Host"},"joiner":{"user_id":"guest-1","display_name":"Guest"},"platform":"EFOOTBALL_ANDROID","series_format":"SINGLE","team_type":"DREAM_TEAM","rules":{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5},"status":"READY_CHECK","host_ready":false,"joiner_ready":false,"host_next_ready":false,"joiner_next_ready":false,"join_method":null,"current_game_no":1,"max_games":1,"wins_needed":1,"host_series_wins":0,"joiner_series_wins":0,"series_result":null,"expires_at":"2026-12-18T12:05:00Z","created_at":"2026-12-18T12:00:00Z","updated_at":"2026-12-18T12:00:00Z"}"""
}
