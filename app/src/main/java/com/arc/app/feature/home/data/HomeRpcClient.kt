package com.arc.app.feature.home.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonObject
import java.io.IOException
import javax.inject.Inject

/**
 * Result of one raw `home_*` RPC invocation.
 *
 * The `{"ok": ...}` envelope is decoded separately by the pure decoders in
 * [HomeRpcDecoders]; this layer only transports the body and maps transport
 * failures. RPC-level errors (`NOT_AUTHENTICATED`, ...) arrive as a body with
 * `ok = false` and are surfaced by the decoder as [HomeRpcError.Server].
 */
sealed interface HomeRpcResult {
    data class Success(val body: String) : HomeRpcResult
    data class Failure(val error: HomeRpcError) : HomeRpcResult
}

sealed interface HomeRpcError {
    data class Auth(val statusCode: Int) : HomeRpcError
    data class Http(val statusCode: Int) : HomeRpcError
    data object Offline : HomeRpcError
    data object Serialization : HomeRpcError
    data class Server(val code: String, val message: String, val retryable: Boolean) : HomeRpcError
}

/** Seam for the six `home_*` RPCs; tests fake this interface. */
interface HomeRpcClient {
    suspend fun rpc(function: String): HomeRpcResult
}

/**
 * Live implementation over the shared Supabase client (same singleton that
 * owns Auth), so PostgREST sends the authenticated user's access token and
 * the SECURITY DEFINER RPCs authorize with `auth.uid()`.
 */
class SupabaseHomeRpcClient @Inject constructor(
    private val supabase: SupabaseClient,
) : HomeRpcClient {

    override suspend fun rpc(function: String): HomeRpcResult {
        if (supabase.auth.currentUserOrNull() == null) {
            return HomeRpcResult.Failure(HomeRpcError.Auth(HTTP_UNAUTHORIZED))
        }
        return try {
            val response = supabase.postgrest.rpc(
                function = function,
                parameters = buildJsonObject { },
            )
            HomeRpcResult.Success(response.data)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: RestException) {
            val status = error.statusCode
            HomeRpcResult.Failure(
                if (status == HTTP_UNAUTHORIZED) HomeRpcError.Auth(status)
                else HomeRpcError.Http(status),
            )
        } catch (_: IOException) {
            HomeRpcResult.Failure(HomeRpcError.Offline)
        } catch (_: Exception) {
            // Do not log the response or exception: RPC payloads may contain private data.
            HomeRpcResult.Failure(HomeRpcError.Serialization)
        }
    }

    companion object {
        private const val HTTP_UNAUTHORIZED = 401
    }
}
