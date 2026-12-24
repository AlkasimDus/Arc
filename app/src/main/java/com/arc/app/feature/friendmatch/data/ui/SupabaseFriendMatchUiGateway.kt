package com.arc.app.feature.friendmatch.data.ui

import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchGatewayResult
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRequest
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRpcError
import com.arc.app.feature.friendmatch.ui.common.FriendMatchTransportError
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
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
        val rpc = friendMatchRpcCallFor(request)
            ?: return FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Transport(FriendMatchTransportError.Offline),
            )
        if (supabase.auth.currentUserOrNull() == null) {
            return FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Transport(FriendMatchTransportError.Auth(HTTP_UNAUTHORIZED)),
            )
        }

        return try {
            val response = supabase.postgrest.rpc(
                function = rpc.function,
                parameters = rpc.parameters,
            )
            @Suppress("UNCHECKED_CAST")
            when (val result = decodeFriendMatchRpcResponse(request, response.data)) {
                is FriendMatchGatewayResult.Success<*> ->
                    FriendMatchGatewayResult.Success(result.value as T)
                is FriendMatchGatewayResult.Failure -> result
            }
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
}

/**
 * Maps typed requests to RPCs present in the checked-in Friend Match
 * migrations. In particular, the deployed contract names are `fm_list_rooms`
 * and `fm_get_my_history` (not the unimplemented aliases `fm_list_listings`
 * and `fm_list_match_history`).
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
    else -> null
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
): FriendMatchGatewayResult<Any?> = try {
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
        FriendMatchGatewayResult.Success(decodeFriendMatchPayload(request, data))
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
    is FriendMatchRequest.GetMyHistory -> decodePage<FriendMatchHistoryItemWire>(data).toUi(FriendMatchHistoryItemWire::toUi)
    FriendMatchRequest.GetMyStats -> decodeField<FriendMatchPlayerStatsWire>(data).toUi()
    else -> throw SerializationException("No Friend Match UI DTO for this RPC")
}

private inline fun <reified T> decodePage(data: JsonObject): FriendMatchPageWire<T> =
    friendMatchUiJson.decodeFromJsonElement(data)

private inline fun <reified T> decodeField(data: JsonObject, field: String? = null): T =
    friendMatchUiJson.decodeFromJsonElement(if (field == null) data else data.getValue(field))

private const val HTTP_UNAUTHORIZED = 401
