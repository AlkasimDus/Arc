package com.arc.app.core.domain

import io.github.jan.supabase.exceptions.RestException
import kotlinx.serialization.SerializationException

/**
 * Repository error model (docs/06-architecture.md §7): every failure is mapped
 * here at the repository boundary — screens never see raw exceptions.
 */
sealed interface AppError {
    /** No connectivity / request never left the device. */
    data object Network : AppError

    /** Server answered with an HTTP error status. */
    data class Http(val statusCode: Int) : AppError

    /** Payload did not match the expected shape. */
    data object Serialization : AppError

    /** Anything unmapped — logged, shown as generic copy. */
    data object Unknown : AppError
}

/** Uniform repository return type carrying either data or an [AppError]. */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

/** Maps a thrown exception to the [AppError] shown to users (docs/06 §7). */
fun Throwable.toAppError(): AppError = when (this) {
    is RestException -> AppError.Http(statusCode)
    is SerializationException -> AppError.Serialization
    is java.io.IOException -> AppError.Network // includes HttpRequestException
    else -> AppError.Unknown
}
