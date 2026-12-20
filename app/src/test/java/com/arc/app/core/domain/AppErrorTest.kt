package com.arc.app.core.domain

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

/** Error-mapping contract (docs/06 §7) — exceptions never cross repositories raw. */
class AppErrorTest {

    @Test
    fun `io failures map to network`() {
        assertEquals(AppError.Network, IOException("boom").toAppError())
    }

    @Test
    fun `serialization failures map to serialization`() {
        assertEquals(AppError.Serialization, SerializationException("bad shape").toAppError())
    }

    @Test
    fun `unexpected failures map to unknown`() {
        assertEquals(AppError.Unknown, IllegalStateException("surprise").toAppError())
    }
}
