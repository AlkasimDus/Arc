package com.arc.app.feature.friendmatch.ui.requests

import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRpcError
import com.arc.app.feature.friendmatch.ui.common.MatchRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-29 — request create/browse/accept/cancel and single-winner handling. */
class RequestsReducerTest {

    @Test
    fun `accept uses idempotency key and blocks duplicate clicks`() {
        val starting = RequestsUiState(
            requests = listOf(MatchRequestCardUi(requestId = "req-1")),
        )
        val accepting = reduceRequests(starting, RequestsIntent.Accept("req-1", "key-1"))
        assertEquals("req-1", accepting.acceptingRequestId)
        assertEquals("key-1", accepting.acceptIdempotencyKey)
        assertEquals(accepting, reduceRequests(accepting, RequestsIntent.Accept("req-1", "key-2")))
    }

    @Test
    fun `request taken refreshes from server rather than mutating locally`() {
        val accepting = reduceRequests(RequestsUiState(), RequestsIntent.Accept("req-1", "key-1"))
        val failed = reduceRequests(
            accepting,
            RequestsIntent.ActionFailed(
                FriendMatchFailure.Rpc(FriendMatchRpcError(FriendMatchErrorCode.REQUEST_TAKEN, "taken", false)),
            ),
        )
        assertTrue(failed.isLoading)
        assertEquals(null, failed.acceptingRequestId)
        assertTrue(failed.inlineFailure is FriendMatchFailure.Rpc)
    }

    @Test
    fun `draft validation enforces TTL and rules`() {
        val invalid = MatchRequestDraft(ttlMinutes = 31)
        assertTrue(validateRequestDraft(invalid).containsKey("ttl"))
        val valid = MatchRequestDraft(
            seriesFormat = SeriesFormatUi.BO3,
            ttlMinutes = 15,
        )
        assertTrue(validateRequestDraft(valid).isEmpty())
    }

    @Test
    fun `loaded page appends when cursor present`() {
        val first = reduceRequests(
            RequestsUiState(),
            RequestsIntent.RequestsLoaded(PageUi(listOf(MatchRequestCardUi(requestId = "r1")), "next"), false),
        )
        val second = reduceRequests(
            first,
            RequestsIntent.RequestsLoaded(PageUi(listOf(MatchRequestCardUi(requestId = "r2")), null), true),
        )
        assertEquals(listOf("r1", "r2"), second.requests.map { it.requestId })
        assertEquals(null, second.nextCursor)
    }
}
