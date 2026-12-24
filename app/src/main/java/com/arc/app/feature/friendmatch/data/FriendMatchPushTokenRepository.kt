package com.arc.app.feature.friendmatch.data

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.toAppError
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * ARC-21 (Agent 3): Friend Match push-token lifecycle client.
 *
 * Thin RPC client over `fm_register_push_token` / `fm_deactivate_push_token`
 * (migration 20261223020001). Tokens are provider-neutral opaque strings;
 * no push vendor is imported. Registration is idempotent per
 * `p_idempotency_key`, deactivation is owner-only and idempotent, and the
 * server never echoes the token back.
 *
 * Logout cleanup: queue the current token in [PushTokenUnlinkQueue]
 * first (local state becomes unusable immediately), then [deactivate]
 * when online. The RPC layer remains the authority.
 */
interface FriendMatchPushTokenRepository {
    suspend fun registerPushToken(deviceId: UUID, token: String): AppResult<Unit>
    suspend fun deactivatePushToken(deviceId: UUID): AppResult<Unit>
}

class SupabaseFriendMatchPushTokenRepository(
    private val supabase: SupabaseClient,
) : FriendMatchPushTokenRepository {

    override suspend fun registerPushToken(deviceId: UUID, token: String): AppResult<Unit> {
        if (token.isBlank() || token.length < 10 || token.length > 4096) {
            return AppResult.Failure(AppError.Unknown)
        }
        return callRpc(
            function = "fm_register_push_token",
            parameters = buildJsonObject {
                put("p_device_id", deviceId.toString())
                put("p_token", token)
                put("p_platform", "ANDROID")
                put("p_idempotency_key", UUID.randomUUID().toString())
            },
        )
    }

    override suspend fun deactivatePushToken(deviceId: UUID): AppResult<Unit> =
        callRpc(
            function = "fm_deactivate_push_token",
            parameters = buildJsonObject {
                put("p_device_id", deviceId.toString())
                put("p_idempotency_key", UUID.randomUUID().toString())
            },
        )

    private suspend fun callRpc(function: String, parameters: JsonObject): AppResult<Unit> {
        if (supabase.auth.currentUserOrNull() == null) {
            return AppResult.Failure(AppError.Unknown)
        }
        return try {
            val result = supabase.postgrest.rpc(function = function, parameters = parameters)
            val envelope = Json.parseToJsonElement(result.data).jsonObject
            val ok = (envelope["ok"] as? JsonPrimitive)?.booleanOrNull == true
            if (ok) {
                AppResult.Success(Unit)
            } else {
                // Server error envelope (RATE_LIMITED / INVALID_STATE / ...):
                // keep the frozen error surface server-side; surface as a
                // generic failure rather than inventing client codes.
                AppResult.Failure(AppError.Unknown)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppResult.Failure(t.toAppError())
        }
    }
}
