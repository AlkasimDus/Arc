package com.arc.app.feature.home.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Wire envelope for every `home_*` RPC (ARC-49):
 * success `{"ok": true, "data": ...}`, failure
 * `{"ok": false, "error": {"code": ..., "message": ..., "retryable": ...}}`.
 */
@Serializable
internal data class HomeEnvelopeWire(
    val ok: Boolean,
    val data: JsonElement? = null,
    val error: HomeErrorWire? = null,
)

@Serializable
internal data class HomeErrorWire(
    val code: String,
    val message: String,
    val retryable: Boolean = false,
)
