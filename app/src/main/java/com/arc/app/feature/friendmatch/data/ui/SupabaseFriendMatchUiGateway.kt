package com.arc.app.feature.friendmatch.data.ui

import com.arc.app.feature.friendmatch.ui.common.FriendCardUi
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchGatewayResult
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRequest
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRpcError
import com.arc.app.feature.friendmatch.ui.common.FriendMatchTransportError
import com.arc.app.feature.friendmatch.ui.common.FriendRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.requests.MatchRequestDraft
import com.arc.app.feature.friendmatch.ui.createroom.CreateListingInput
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import java.io.IOException
import javax.inject.Inject

/** Named PostgREST RPC and JSON args derived from one typed UI request. */
internal data class FriendMatchRpcCall(
    val function: String,
    val parameters: JsonObject,
)

/**
 * The `FriendMatchUiGateway` implementation used by the Android app. The
 * injected client is the same singleton that owns Auth, so PostgREST sends
 * the currently authenticated user's access token and lets the SQL RPCs
 * authorize with `auth.uid()`.
 */
class SupabaseFriendMatchUiGateway @Inject constructor(
    private val supabase: SupabaseClient,
) : com.arc.app.feature.friendmatch.ui.common.FriendMatchUiGateway {

    override suspend fun <T> call(request: FriendMatchRequest<T>): FriendMatchGatewayResult<T> {
        // Listing friends and incoming friend requests is one UI operation backed
        // by two RPCs (`fm_list_friends` + `fm_list_friend_requests`); every
        // other request maps to exactly one RPC.
        if (request is FriendMatchRequest.ListFriendsAndRequests) {
            @Suppress("UNCHECKED_CAST")
            return callFriendsAndRequests(request) as FriendMatchGatewayResult<T>
        }
        val rpc = friendMatchRpcCallFor(request)
            ?: return FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Transport(FriendMatchTransportError.Offline),
            )
        if (supabase.auth.currentUserOrNull() == null) {
            return FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Transport(FriendMatchTransportError.Auth(HTTP_UNAUTHORIZED)),
            )
        }
        return when (val body = rpcBody(rpc)) {
            is FriendMatchGatewayResult.Failure -> body
            is FriendMatchGatewayResult.Success -> {
                @Suppress("UNCHECKED_CAST")
                when (val result = decodeFriendMatchRpcResponse(request, body.value)) {
                    is FriendMatchGatewayResult.Success<*> ->
                        FriendMatchGatewayResult.Success(result.value as T)
                    is FriendMatchGatewayResult.Failure -> result
                }
            }
        }
    }

    private suspend fun callFriendsAndRequests(
        request: FriendMatchRequest.ListFriendsAndRequests,
    ): FriendMatchGatewayResult<Pair<PageUi<FriendCardUi>, PageUi<FriendRequestCardUi>>> {
        if (supabase.auth.currentUserOrNull() == null) {
            return FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Transport(FriendMatchTransportError.Auth(HTTP_UNAUTHORIZED)),
            )
        }
        val cursorParameters = buildJsonObject {
            put("p_cursor", request.cursor)
            put("p_limit", request.limit.toInt())
        }
        val friendsBody = when (
            val result = rpcBody(FriendMatchRpcCall("fm_list_friends", cursorParameters))
        ) {
            is FriendMatchGatewayResult.Failure -> return result
            is FriendMatchGatewayResult.Success -> result.value
        }
        val requestsBody = when (
            val result = rpcBody(FriendMatchRpcCall("fm_list_friend_requests", cursorParameters))
        ) {
            is FriendMatchGatewayResult.Failure -> return result
            is FriendMatchGatewayResult.Success -> result.value
        }
        val friends = when (val decoded = decodeFriendMatchFriendsPage(friendsBody)) {
            is FriendMatchGatewayResult.Failure -> return decoded
            is FriendMatchGatewayResult.Success -> decoded.value
        }
        val friendRequests = when (
            val decoded = decodeFriendMatchFriendRequestsPage(requestsBody)
        ) {
            is FriendMatchGatewayResult.Failure -> return decoded
            is FriendMatchGatewayResult.Success -> decoded.value
        }
        return FriendMatchGatewayResult.Success(friends to friendRequests)
    }

    /** Single PostgREST invocation with the shared error mapping; returns the raw body. */
    private suspend fun rpcBody(call: FriendMatchRpcCall): FriendMatchGatewayResult<String> =
        try {
            val response = supabase.postgrest.rpc(
                function = call.function,
                parameters = call.parameters,
            )
            FriendMatchGatewayResult.Success(response.data)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: RestException) {
            val status = error.statusCode
            FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Transport(
                    if (status == HTTP_UNAUTHORIZED) FriendMatchTransportError.Auth(status)
                    else FriendMatchTransportError.Http(status),
                ),
            )
        } catch (_: IOException) {
            FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Transport(FriendMatchTransportError.Offline),
            )
        } catch (_: Exception) {
            // Do not log the response or exception: RPC messages may contain private data.
            FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Transport(FriendMatchTransportError.Serialization),
            )
        }
}

/**
 * Maps typed requests to the frozen `fm_*` RPC names (§4). In particular, the
 * deployed contract names are `fm_list_rooms` and `fm_get_my_history` (not
 * the unimplemented aliases `fm_list_listings` and `fm_list_match_history`).
 * The friend-listing RPCs (`fm_list_friends`, `fm_list_friend_requests`)
 * come from the same §4 signature table; the composite `ListFriendsAndRequests`
 * request is handled separately by `callFriendsAndRequests`.
 */
internal fun friendMatchRpcCallFor(request: FriendMatchRequest<*>): FriendMatchRpcCall? = when (request) {
    is FriendMatchRequest.ListRooms -> FriendMatchRpcCall(
        function = "fm_list_rooms",
        parameters = buildJsonObject {
            put("p_platform", request.filters.platform.wire)
            put("p_series_format", request.filters.seriesFormat?.wire)
            put("p_team_type", request.filters.teamType?.wire)
            put("p_region", request.filters.region)
            put("p_language", request.filters.language)
            put("p_cursor", request.cursor)
            put("p_limit", request.limit.toInt())
        },
    )
    is FriendMatchRequest.CreateListing -> FriendMatchRpcCall(
        function = "fm_create_listing",
        parameters = request.input.toRpcParameters(),
    )
    is FriendMatchRequest.JoinListing -> FriendMatchRpcCall(
        function = "fm_join_listing",
        parameters = buildJsonObject {
            put("p_listing_id", request.listingId)
            put("p_platform", request.platform.wire)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.ListRequests -> FriendMatchRpcCall(
        function = "fm_list_requests",
        parameters = buildJsonObject {
            put("p_platform", request.filters.platform.wire)
            put("p_series_format", request.filters.seriesFormat?.wire)
            put("p_team_type", request.filters.teamType?.wire)
            put("p_region", request.filters.region)
            put("p_language", request.filters.language)
            put("p_cursor", request.cursor)
            put("p_limit", request.limit.toInt())
        },
    )
    is FriendMatchRequest.CreateRequest -> FriendMatchRpcCall(
        function = "fm_create_request",
        parameters = request.draft.toRpcParameters(request.idempotencyKey),
    )
    is FriendMatchRequest.AcceptRequest -> FriendMatchRpcCall(
        function = "fm_accept_request",
        parameters = buildJsonObject {
            put("p_request_id", request.requestId)
            put("p_platform", request.platform.wire)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.CancelRequest -> FriendMatchRpcCall(
        function = "fm_cancel_request",
        parameters = buildJsonObject {
            put("p_request_id", request.requestId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.GetMyHistory -> FriendMatchRpcCall(
        function = "fm_get_my_history",
        parameters = buildJsonObject {
            put("p_cursor", request.cursor)
            put("p_limit", request.limit.toInt())
        },
    )
    FriendMatchRequest.GetMyStats -> FriendMatchRpcCall(
        function = "fm_get_my_stats",
        parameters = buildJsonObject { },
    )
    is FriendMatchRequest.GetSession -> FriendMatchRpcCall(
        function = "fm_get_session",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
        },
    )
    is FriendMatchRequest.SetReady -> FriendMatchRpcCall(
        function = "fm_set_ready",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_ready", request.ready)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.SetJoinMethod -> FriendMatchRpcCall(
        function = "fm_set_join_method",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_join_method", request.method.wire)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.SetGameCode -> FriendMatchRpcCall(
        function = "fm_set_game_code",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_game_no", request.gameNo.toInt())
            put("p_code", request.code)
            put("p_password", request.password)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.GetGameCode -> FriendMatchRpcCall(
        function = "fm_get_game_code",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_game_no", request.gameNo.toInt())
            put("p_reveal_attempt_id", request.revealAttemptId)
        },
    )
    is FriendMatchRequest.MarkInRoom -> FriendMatchRpcCall(
        function = "fm_mark_in_room",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.StartGame -> FriendMatchRpcCall(
        function = "fm_start_game",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_game_no", request.gameNo.toInt())
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.SendInGameReminder -> FriendMatchRpcCall(
        function = "fm_send_in_game_reminder",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.RemoveParticipant -> FriendMatchRpcCall(
        function = "fm_remove_participant",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_user_id", request.userId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.LeaveSession -> FriendMatchRpcCall(
        function = "fm_leave_session",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.CloseSession -> FriendMatchRpcCall(
        function = "fm_close_session",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.SubmitResult -> FriendMatchRpcCall(
        function = "fm_submit_result",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_game_no", request.gameNo.toInt())
            put("p_host_score", request.hostScore.toInt())
            put("p_joiner_score", request.joinerScore.toInt())
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.ConfirmResult -> FriendMatchRpcCall(
        function = "fm_confirm_result",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_game_no", request.gameNo.toInt())
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.DisputeResult -> FriendMatchRpcCall(
        function = "fm_dispute_result",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_game_no", request.gameNo.toInt())
            put("p_reason", request.reason)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.StartNextGame -> FriendMatchRpcCall(
        function = "fm_start_next_game",
        parameters = buildJsonObject {
            put("p_session_id", request.sessionId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.GetHeadToHead -> FriendMatchRpcCall(
        function = "fm_get_head_to_head",
        parameters = buildJsonObject {
            put("p_opponent_id", request.opponentId)
            put("p_cursor", request.cursor)
            put("p_limit", request.limit.toInt())
        },
    )
    is FriendMatchRequest.SendFriendRequest -> FriendMatchRpcCall(
        function = "fm_send_friend_request",
        parameters = buildJsonObject {
            put("p_recipient_id", request.recipientId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.CancelFriendRequest -> FriendMatchRpcCall(
        function = "fm_cancel_friend_request",
        parameters = buildJsonObject {
            put("p_request_id", request.requestId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.RespondFriendRequest -> FriendMatchRpcCall(
        function = "fm_respond_friend_request",
        parameters = buildJsonObject {
            put("p_request_id", request.requestId)
            put("p_accept", request.accept)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.RemoveFriend -> FriendMatchRpcCall(
        function = "fm_remove_friend",
        parameters = buildJsonObject {
            put("p_user_id", request.userId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.BlockUser -> FriendMatchRpcCall(
        function = "fm_block_user",
        parameters = buildJsonObject {
            put("p_user_id", request.userId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.UnblockUser -> FriendMatchRpcCall(
        function = "fm_unblock_user",
        parameters = buildJsonObject {
            put("p_user_id", request.userId)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    is FriendMatchRequest.ReportUser -> FriendMatchRpcCall(
        function = "fm_report_user",
        parameters = buildJsonObject {
            put("p_user_id", request.userId)
            put("p_category", request.category.wire)
            put("p_session_id", request.sessionId)
            put("p_detail", request.detail)
            put("p_idempotency_key", request.idempotencyKey)
        },
    )
    // ListFriendsAndRequests is a composite of two RPCs handled by
    // `callFriendsAndRequests`, never a single call.
    is FriendMatchRequest.ListFriendsAndRequests -> null
}

private fun CreateListingInput.toRpcParameters(): JsonObject = buildJsonObject {
    put("p_platform", platform.wire)
    put("p_series_format", seriesFormat.wire)
    put("p_team_type", teamType.wire)
    put("p_region", region)
    put("p_language", language)
    put("p_rules", rules.toRpcJson())
    put("p_ttl_minutes", ttlMinutes)
    put("p_room_code", roomCode)
    put("p_room_password", roomPassword)
    put("p_idempotency_key", idempotencyKey)
}

private fun MatchRequestDraft.toRpcParameters(idempotencyKey: String): JsonObject = buildJsonObject {
    put("p_platform", com.arc.app.feature.friendmatch.ui.common.PlatformUi.EFOOTBALL_ANDROID.wire)
    put("p_series_format", seriesFormat.wire)
    put("p_team_type", teamType.wire)
    put("p_region", region?.trim()?.takeIf(String::isNotEmpty))
    put("p_language", language?.trim()?.takeIf(String::isNotEmpty))
    put("p_rules", rules.toRpcJson())
    put("p_ttl_minutes", ttlMinutes)
    put("p_idempotency_key", idempotencyKey)
}

private fun MatchRulesUi.toRpcJson() = buildJsonObject {
    put("match_length_minutes", matchLengthMinutes)
    put("extra_time", extraTime)
    put("penalties", penalties)
    put("max_substitutions", maxSubstitutions)
}

/** Decodes the frozen `{"ok":...,"data":...}` RPC envelope into screen DTOs. */
internal fun decodeFriendMatchRpcResponse(
    request: FriendMatchRequest<*>,
    body: String,
): FriendMatchGatewayResult<Any?> = decodeFriendMatchEnvelope(body) { data ->
    decodeFriendMatchPayload(request, data)
}

/** Decodes an `fm_list_friends` body into a friend page. */
internal fun decodeFriendMatchFriendsPage(
    body: String,
): FriendMatchGatewayResult<PageUi<FriendCardUi>> = decodeFriendMatchEnvelope(body) { data ->
    decodePage<FriendMatchFriendWire>(data).toUi(FriendMatchFriendWire::toUi)
}

/** Decodes an `fm_list_friend_requests` body into a friend-request page. */
internal fun decodeFriendMatchFriendRequestsPage(
    body: String,
): FriendMatchGatewayResult<PageUi<FriendRequestCardUi>> = decodeFriendMatchEnvelope(body) { data ->
    decodePage<FriendMatchFriendRequestWire>(data).toUi(FriendMatchFriendRequestWire::toUi)
}

private inline fun <T> decodeFriendMatchEnvelope(
    body: String,
    decodeData: (JsonObject) -> T,
): FriendMatchGatewayResult<T> = try {
    val envelope = friendMatchUiJson.decodeFromString<FriendMatchRpcEnvelopeWire>(body)
    if (!envelope.ok) {
        val error = envelope.error ?: throw SerializationException("Friend Match error without details")
        val code = FriendMatchErrorCode.entries.firstOrNull { it.wire == error.code }
            ?: throw SerializationException("Unknown Friend Match error code")
        FriendMatchGatewayResult.Failure(
            FriendMatchFailure.Rpc(
                FriendMatchRpcError(
                    code = code,
                    message = error.message,
                    retryable = code == FriendMatchErrorCode.RATE_LIMITED || error.retryAfterSeconds != null,
                    retryAfterSeconds = error.retryAfterSeconds?.toLong(),
                ),
            ),
        )
    } else {
        val data = envelope.data ?: throw SerializationException("Friend Match success without data")
        FriendMatchGatewayResult.Success(decodeData(data))
    }
} catch (_: Exception) {
    FriendMatchGatewayResult.Failure(
        FriendMatchFailure.Transport(FriendMatchTransportError.Serialization),
    )
}

private fun decodeFriendMatchPayload(request: FriendMatchRequest<*>, data: JsonObject): Any = when (request) {
    is FriendMatchRequest.ListRooms -> decodePage<FriendMatchRoomListingWire>(data).toUi(FriendMatchRoomListingWire::toUi)
    is FriendMatchRequest.CreateListing -> decodeField<FriendMatchRoomListingWire>(data, "listing").toUi()
    is FriendMatchRequest.JoinListing -> decodeField<FriendMatchSessionWire>(data, "session").toUi()
    is FriendMatchRequest.ListRequests -> decodePage<FriendMatchRequestWire>(data).toUi(FriendMatchRequestWire::toUi)
    is FriendMatchRequest.CreateRequest,
    is FriendMatchRequest.CancelRequest -> decodeField<FriendMatchRequestWire>(data, "request").toUi()
    is FriendMatchRequest.AcceptRequest -> decodeField<FriendMatchSessionWire>(data, "session").toUi()
    is FriendMatchRequest.GetSession,
    is FriendMatchRequest.SetReady,
    is FriendMatchRequest.SetJoinMethod,
    is FriendMatchRequest.MarkInRoom,
    is FriendMatchRequest.StartGame,
    is FriendMatchRequest.StartNextGame -> decodeSessionWithAttempt(data, "current_attempt")
    is FriendMatchRequest.SetGameCode -> decodeField<FriendMatchSessionWire>(data, "session").toUi()
    is FriendMatchRequest.GetGameCode -> decodeField<FriendMatchGameCodeWire>(data).toUi()
    is FriendMatchRequest.SubmitResult,
    is FriendMatchRequest.ConfirmResult,
    is FriendMatchRequest.DisputeResult -> decodeSessionWithAttempt(data, "attempt")
    is FriendMatchRequest.SendInGameReminder,
    is FriendMatchRequest.RemoveParticipant,
    is FriendMatchRequest.LeaveSession,
    is FriendMatchRequest.CloseSession,
    is FriendMatchRequest.RemoveFriend,
    is FriendMatchRequest.BlockUser,
    is FriendMatchRequest.UnblockUser,
    is FriendMatchRequest.ReportUser -> decodeField<FriendMatchChangedWire>(data).toUi()
    is FriendMatchRequest.GetMyHistory -> decodePage<FriendMatchHistoryItemWire>(data).toUi(FriendMatchHistoryItemWire::toUi)
    FriendMatchRequest.GetMyStats -> decodeField<FriendMatchPlayerStatsWire>(data).toUi()
    is FriendMatchRequest.GetHeadToHead -> decodeField<FriendMatchHeadToHeadWire>(data).toUi()
    is FriendMatchRequest.SendFriendRequest,
    is FriendMatchRequest.CancelFriendRequest,
    is FriendMatchRequest.RespondFriendRequest ->
        // Friend-request mutations return a FriendRequestCard, except an
        // accepted respond which may return the resulting FriendCard.
        if ("request_id" in data) decodeField<FriendMatchFriendRequestWire>(data).toUi()
        else decodeField<FriendMatchFriendWire>(data).toUi()
    is FriendMatchRequest.ListFriendsAndRequests ->
        throw SerializationException("Composite friends request has no single-RPC payload")
}

private inline fun <reified T> decodePage(data: JsonObject): FriendMatchPageWire<T> =
    friendMatchUiJson.decodeFromJsonElement(data)

private inline fun <reified T> decodeField(data: JsonObject, field: String? = null): T =
    friendMatchUiJson.decodeFromJsonElement(if (field == null) data else data.getValue(field))

private const val HTTP_UNAUTHORIZED = 401
