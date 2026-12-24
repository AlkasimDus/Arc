package com.arc.app.feature.friendmatch.data.ui

import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.FriendMatchGatewayResult
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRequest
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendCardUi
import com.arc.app.feature.friendmatch.ui.common.FriendRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.GameAttemptUi
import com.arc.app.feature.friendmatch.ui.common.HeadToHeadUi
import com.arc.app.feature.friendmatch.ui.common.JoinMethodUi
import com.arc.app.feature.friendmatch.ui.common.MatchRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.ReportCategoryUi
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
        assertEquals("EFOOTBALL_ANDROID", join.parameters.getValue("p_platform").jsonPrimitive.content)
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

    @Test
    fun `join RPC envelope preserves each stable error code`() {
        val request = FriendMatchRequest.JoinListing(
            listingId = "listing-1",
            platform = PlatformUi.EFOOTBALL_ANDROID,
            idempotencyKey = "join-key",
        )
        listOf(
            FriendMatchErrorCode.ALREADY_IN_SESSION,
            FriendMatchErrorCode.PLATFORM_MISMATCH,
            FriendMatchErrorCode.ROOM_FULL,
            FriendMatchErrorCode.ROOM_EXPIRED,
            FriendMatchErrorCode.BLOCKED,
        ).forEach { expectedCode ->
            val decoded = decodeFriendMatchRpcResponse(
                request,
                """{"ok":false,"error":{"code":"${expectedCode.wire}","message":"server detail","retryable":false}}""",
            )
            assertTrue("${expectedCode.wire} should remain an RPC failure", decoded is FriendMatchGatewayResult.Failure)
            val failure = (decoded as FriendMatchGatewayResult.Failure).failure
            assertTrue(failure is FriendMatchFailure.Rpc)
            assertEquals(expectedCode, (failure as FriendMatchFailure.Rpc).error.code)
        }
    }

    @Test
    fun `session and lobby requests use the deployed fm_* session RPCs`() {
        val getSession = friendMatchRpcCallFor(FriendMatchRequest.GetSession("session-1"))!!
        assertEquals("fm_get_session", getSession.function)
        assertEquals("session-1", getSession.parameters.getValue("p_session_id").jsonPrimitive.content)

        val setReady = friendMatchRpcCallFor(
            FriendMatchRequest.SetReady("session-1", true, "ready-key"),
        )!!
        assertEquals("fm_set_ready", setReady.function)
        assertEquals(true, setReady.parameters.getValue("p_ready").jsonPrimitive.boolean)

        val setJoinMethod = friendMatchRpcCallFor(
            FriendMatchRequest.SetJoinMethod("session-1", JoinMethodUi.OVERLAY, "join-method-key"),
        )!!
        assertEquals("fm_set_join_method", setJoinMethod.function)
        assertEquals("OVERLAY", setJoinMethod.parameters.getValue("p_join_method").jsonPrimitive.content)

        val setGameCode = friendMatchRpcCallFor(
            FriendMatchRequest.SetGameCode("session-1", 2.toShort(), "00123456", "passphrase", "code-key"),
        )!!
        assertEquals("fm_set_game_code", setGameCode.function)
        assertEquals(2, setGameCode.parameters.getValue("p_game_no").jsonPrimitive.int)
        assertEquals("00123456", setGameCode.parameters.getValue("p_code").jsonPrimitive.content)

        val reveal = friendMatchRpcCallFor(
            FriendMatchRequest.GetGameCode("session-1", 2.toShort(), "reveal-attempt-1"),
        )!!
        assertEquals("fm_get_game_code", reveal.function)
        assertEquals("reveal-attempt-1", reveal.parameters.getValue("p_reveal_attempt_id").jsonPrimitive.content)

        assertEquals(
            "fm_mark_in_room",
            friendMatchRpcCallFor(FriendMatchRequest.MarkInRoom("session-1", "k"))!!.function,
        )
        val startGame = friendMatchRpcCallFor(FriendMatchRequest.StartGame("session-1", 1.toShort(), "k"))!!
        assertEquals("fm_start_game", startGame.function)
        assertEquals(1, startGame.parameters.getValue("p_game_no").jsonPrimitive.int)
        assertEquals(
            "fm_send_in_game_reminder",
            friendMatchRpcCallFor(FriendMatchRequest.SendInGameReminder("session-1", "k"))!!.function,
        )
        val remove = friendMatchRpcCallFor(
            FriendMatchRequest.RemoveParticipant("session-1", "guest-1", "k"),
        )!!
        assertEquals("fm_remove_participant", remove.function)
        assertEquals("guest-1", remove.parameters.getValue("p_user_id").jsonPrimitive.content)
        assertEquals(
            "fm_leave_session",
            friendMatchRpcCallFor(FriendMatchRequest.LeaveSession("session-1", "k"))!!.function,
        )
        assertEquals(
            "fm_close_session",
            friendMatchRpcCallFor(FriendMatchRequest.CloseSession("session-1", "k"))!!.function,
        )
    }

    @Test
    fun `result requests use the deployed fm_* result RPCs with integer scores`() {
        val submit = friendMatchRpcCallFor(
            FriendMatchRequest.SubmitResult("session-1", 1.toShort(), 2.toShort(), 0.toShort(), "submit-key"),
        )!!
        assertEquals("fm_submit_result", submit.function)
        assertEquals(2, submit.parameters.getValue("p_host_score").jsonPrimitive.int)
        assertEquals(0, submit.parameters.getValue("p_joiner_score").jsonPrimitive.int)

        val confirm = friendMatchRpcCallFor(FriendMatchRequest.ConfirmResult("session-1", 1.toShort(), "confirm-key"))!!
        assertEquals("fm_confirm_result", confirm.function)
        assertEquals(1, confirm.parameters.getValue("p_game_no").jsonPrimitive.int)

        val dispute = friendMatchRpcCallFor(
            FriendMatchRequest.DisputeResult("session-1", 1.toShort(), "wrong score", "dispute-key"),
        )!!
        assertEquals("fm_dispute_result", dispute.function)
        assertEquals("wrong score", dispute.parameters.getValue("p_reason").jsonPrimitive.content)

        assertEquals(
            "fm_start_next_game",
            friendMatchRpcCallFor(FriendMatchRequest.StartNextGame("session-1", "k"))!!.function,
        )
    }

    @Test
    fun `friends safety and head-to-head requests use the contract fm_* names`() {
        val headToHead = friendMatchRpcCallFor(
            FriendMatchRequest.GetHeadToHead("opponent-1", "h2h-cursor", 10.toShort()),
        )!!
        assertEquals("fm_get_head_to_head", headToHead.function)
        assertEquals("opponent-1", headToHead.parameters.getValue("p_opponent_id").jsonPrimitive.content)
        assertEquals(10, headToHead.parameters.getValue("p_limit").jsonPrimitive.int)

        val send = friendMatchRpcCallFor(FriendMatchRequest.SendFriendRequest("user-1", "send-key"))!!
        assertEquals("fm_send_friend_request", send.function)
        assertEquals("user-1", send.parameters.getValue("p_recipient_id").jsonPrimitive.content)

        val cancel = friendMatchRpcCallFor(FriendMatchRequest.CancelFriendRequest("request-1", "cancel-key"))!!
        assertEquals("fm_cancel_friend_request", cancel.function)

        val respond = friendMatchRpcCallFor(
            FriendMatchRequest.RespondFriendRequest("request-1", true, "respond-key"),
        )!!
        assertEquals("fm_respond_friend_request", respond.function)
        assertEquals(true, respond.parameters.getValue("p_accept").jsonPrimitive.boolean)

        assertEquals(
            "fm_remove_friend",
            friendMatchRpcCallFor(FriendMatchRequest.RemoveFriend("user-1", "k"))!!.function,
        )
        assertEquals(
            "fm_block_user",
            friendMatchRpcCallFor(FriendMatchRequest.BlockUser("user-1", "k"))!!.function,
        )
        assertEquals(
            "fm_unblock_user",
            friendMatchRpcCallFor(FriendMatchRequest.UnblockUser("user-1", "k"))!!.function,
        )

        val report = friendMatchRpcCallFor(
            FriendMatchRequest.ReportUser(
                userId = "user-1",
                category = ReportCategoryUi.FAKE_CODE,
                sessionId = "session-1",
                detail = "code never worked",
                idempotencyKey = "report-key",
            ),
        )!!
        assertEquals("fm_report_user", report.function)
        assertEquals("FAKE_CODE", report.parameters.getValue("p_category").jsonPrimitive.content)
        assertEquals("session-1", report.parameters.getValue("p_session_id").jsonPrimitive.content)

        // Friends listing is a composite of two RPCs, never a single call.
        assertEquals(
            null,
            friendMatchRpcCallFor(FriendMatchRequest.ListFriendsAndRequests(cursor = null)),
        )
    }

    @Test
    fun `session mutations decode session and current attempt including null attempt`() {
        val withAttempt = decodeFriendMatchRpcResponse(
            FriendMatchRequest.SetReady("session-1", true, "ready-key"),
            """{"ok":true,"data":{"session":${sessionJson()},"current_attempt":${attemptJson()}}}""",
        )
        assertTrue(withAttempt is FriendMatchGatewayResult.Success)
        val pair = (withAttempt as FriendMatchGatewayResult.Success<*>).value as Pair<*, *>
        assertEquals("session-1", (pair.first as com.arc.app.feature.friendmatch.ui.common.MatchSessionUi).sessionId)
        val attempt = pair.second as GameAttemptUi
        assertEquals(
            com.arc.app.feature.friendmatch.ui.common.GameAttemptStatusUi.READY,
            attempt.status,
        )
        assertEquals(2, attempt.hostScore)
        assertEquals(0, attempt.joinerScore)

        val withoutAttempt = decodeFriendMatchRpcResponse(
            FriendMatchRequest.GetSession("session-1"),
            """{"ok":true,"data":{"session":${sessionJson()},"current_attempt":null}}""",
        )
        assertTrue(withoutAttempt is FriendMatchGatewayResult.Success)
        val nullPair = (withoutAttempt as FriendMatchGatewayResult.Success<*>).value as Pair<*, *>
        assertEquals(null, nullPair.second)

        val submitted = decodeFriendMatchRpcResponse(
            FriendMatchRequest.SubmitResult("session-1", 1.toShort(), 2.toShort(), 0.toShort(), "submit-key"),
            """{"ok":true,"data":{"session":${sessionJson()},"attempt":${attemptJson()}}}""",
        )
        assertTrue(submitted is FriendMatchGatewayResult.Success)
        assertEquals(2, ((submitted as FriendMatchGatewayResult.Success<*>).value as Pair<*, *>).second.let { (it as GameAttemptUi).hostScore })
    }

    @Test
    fun `game code reveal decodes the private code only from fm_get_game_code`() {
        val result = decodeFriendMatchRpcResponse(
            FriendMatchRequest.GetGameCode("session-1", 1.toShort(), "reveal-attempt-1"),
            """{"ok":true,"data":{"session_id":"session-1","game_no":1,"code":"00123456","password":"passphrase","revealed_at":"2026-12-18T12:00:00Z","expires_at":"2026-12-18T12:00:30Z"}}""",
        )
        assertTrue(result is FriendMatchGatewayResult.Success)
        val code = (result as FriendMatchGatewayResult.Success<*>).value as PrivateGameCodeUi
        assertEquals("00123456", code.code)
        assertEquals("passphrase", code.password)
        assertEquals(1, code.gameNo)

        // Code setting returns only the session, never a secret.
        val setResult = decodeFriendMatchRpcResponse(
            FriendMatchRequest.SetGameCode("session-1", 1.toShort(), "00123456", null, "code-key"),
            """{"ok":true,"data":{"session":${sessionJson()}}}""",
        )
        assertTrue(setResult is FriendMatchGatewayResult.Success)
        assertEquals(
            "session-1",
            ((setResult as FriendMatchGatewayResult.Success<*>).value as com.arc.app.feature.friendmatch.ui.common.MatchSessionUi).sessionId,
        )
    }

    @Test
    fun `boolean-only RPCs decode the changed receipt`() {
        val leave = decodeFriendMatchRpcResponse(
            FriendMatchRequest.LeaveSession("session-1", "k"),
            """{"ok":true,"data":{"changed":true}}""",
        )
        assertTrue(leave is FriendMatchGatewayResult.Success)
        assertEquals(true, (leave as FriendMatchGatewayResult.Success<*>).value)

        val report = decodeFriendMatchRpcResponse(
            FriendMatchRequest.ReportUser(
                userId = "user-1",
                category = ReportCategoryUi.SPAM,
                sessionId = null,
                detail = null,
                idempotencyKey = "k",
            ),
            """{"ok":true,"data":{"changed":true}}""",
        )
        assertTrue(report is FriendMatchGatewayResult.Success)
        assertEquals(true, (report as FriendMatchGatewayResult.Success<*>).value)
    }

    @Test
    fun `head-to-head decodes opponent series games and recent matches`() {
        val result = decodeFriendMatchRpcResponse(
            FriendMatchRequest.GetHeadToHead("opponent-1", null, 20.toShort()),
            """{"ok":true,"data":{"opponent":{"user_id":"opponent-1","display_name":"Opponent"},"series":{"wins":2,"losses":1,"draws":0,"win_rate":0.6666667},"games":{"wins":4,"losses":3,"draws":1,"goals_for":9,"goals_against":7,"win_rate":0.5714286},"recent_matches":{"items":[{"session_id":"session-1","opponent":{"user_id":"opponent-1","display_name":"Opponent"},"my_role":"HOST","platform":"EFOOTBALL_ANDROID","series_format":"BO3","team_type":"DREAM_TEAM","status":"COMPLETED","series_result":"WIN","host_series_wins":2,"joiner_series_wins":1,"games":[],"completed_at":"2026-12-18T12:00:00Z"}],"next_cursor":null}}}""",
        )
        assertTrue(result is FriendMatchGatewayResult.Success)
        val headToHead = (result as FriendMatchGatewayResult.Success<*>).value as HeadToHeadUi
        assertEquals("Opponent", headToHead.opponent.displayName)
        assertEquals(2, headToHead.series.wins)
        assertEquals(4, headToHead.games.wins)
        assertEquals("session-1", headToHead.recentMatches.items.single().sessionId)
    }

    @Test
    fun `friends pages and friend mutations decode contract DTOs`() {
        val friends = decodeFriendMatchFriendsPage(
            """{"ok":true,"data":{"items":[{"user":{"user_id":"friend-1","display_name":"Friend"},"created_at":"2026-12-19T12:00:00Z"}],"next_cursor":"friends-next"}}""",
        )
        assertTrue(friends is FriendMatchGatewayResult.Success)
        val friendsPage = (friends as FriendMatchGatewayResult.Success<*>).value as PageUi<*>
        assertEquals("Friend", (friendsPage.items.single() as FriendCardUi).user.displayName)
        assertEquals("friends-next", friendsPage.nextCursor)

        val requests = decodeFriendMatchFriendRequestsPage(
            """{"ok":true,"data":{"items":[{"request_id":"request-1","sender":{"user_id":"sender-1","display_name":"Sender"},"recipient":{"user_id":"me-1","display_name":"Me"},"status":"PENDING","created_at":"2026-12-19T12:00:00Z"}],"next_cursor":null}}""",
        )
        assertTrue(requests is FriendMatchGatewayResult.Success)
        val requestPage = (requests as FriendMatchGatewayResult.Success<*>).value as PageUi<*>
        assertEquals("request-1", (requestPage.items.single() as FriendRequestCardUi).requestId)

        val send = decodeFriendMatchRpcResponse(
            FriendMatchRequest.SendFriendRequest("user-1", "send-key"),
            """{"ok":true,"data":{"request_id":"request-1","sender":{"user_id":"me-1","display_name":"Me"},"recipient":{"user_id":"user-1","display_name":"User"},"status":"PENDING","created_at":"2026-12-19T12:00:00Z"}}""",
        )
        assertTrue(send is FriendMatchGatewayResult.Success)
        assertEquals(
            "request-1",
            ((send as FriendMatchGatewayResult.Success<*>).value as FriendRequestCardUi).requestId,
        )

        // An accepted respond may return the resulting FriendCard instead.
        val accepted = decodeFriendMatchRpcResponse(
            FriendMatchRequest.RespondFriendRequest("request-1", true, "respond-key"),
            """{"ok":true,"data":{"user":{"user_id":"friend-1","display_name":"Friend"},"created_at":"2026-12-19T12:00:00Z"}}""",
        )
        assertTrue(accepted is FriendMatchGatewayResult.Success)
        assertEquals(
            "Friend",
            ((accepted as FriendMatchGatewayResult.Success<*>).value as FriendCardUi).user.displayName,
        )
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

    private fun attemptJson() =
        """{"session_id":"session-1","game_no":1,"attempt_no":1,"status":"READY","host_score":2,"joiner_score":0,"submitted_by":null,"confirmed_at":null,"voided_at":null}"""

    private fun sessionJson() =
        """{"session_id":"session-1","listing_id":"listing-1","request_id":null,"host":{"user_id":"host-1","display_name":"Host"},"joiner":{"user_id":"guest-1","display_name":"Guest"},"platform":"EFOOTBALL_ANDROID","series_format":"SINGLE","team_type":"DREAM_TEAM","rules":{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5},"status":"READY_CHECK","host_ready":false,"joiner_ready":false,"host_next_ready":false,"joiner_next_ready":false,"join_method":null,"current_game_no":1,"max_games":1,"wins_needed":1,"host_series_wins":0,"joiner_series_wins":0,"series_result":null,"expires_at":"2026-12-18T12:05:00Z","created_at":"2026-12-18T12:00:00Z","updated_at":"2026-12-18T12:00:00Z"}"""
}
