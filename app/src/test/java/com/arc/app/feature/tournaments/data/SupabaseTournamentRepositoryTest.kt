package com.arc.app.feature.tournaments.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Timestamp mapping for SCR-08 cards — the Supabase timestamptz wire format
 * (Z, offsets, fractional seconds) must land as correct epoch millis.
 */
class SupabaseTournamentRepositoryTest {

    private fun expectedEpoch(pattern: String, value: String): Long {
        val sdf = SimpleDateFormat(pattern, Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.parse(value)!!.time
    }

    @Test
    fun `parses zulu timestamps`() {
        val expected = expectedEpoch("yyyy-MM-dd'T'HH:mm:ss'Z'", "2026-12-20T18:00:00Z")
        assertEquals(expected, SupabaseTournamentRepository.parseIsoMillis("2026-12-20T18:00:00Z"))
    }

    @Test
    fun `parses fractional seconds with offset`() {
        val expected = expectedEpoch("yyyy-MM-dd'T'HH:mm:ssZ", "2026-12-20T18:00:00+0100")
        assertEquals(
            expected,
            SupabaseTournamentRepository.parseIsoMillis("2026-12-20T18:00:00.123456+01:00"),
        )
    }

    @Test
    fun `garbage yields null instead of crashing`() {
        assertNull(SupabaseTournamentRepository.parseIsoMillis("not-a-date"))
        assertNull(SupabaseTournamentRepository.parseIsoMillis(""))
        assertNotNull(SupabaseTournamentRepository.parseIsoMillis("2026-12-20T18:00:00Z"))
    }
}
