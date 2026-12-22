package com.arc.app.feature.chat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Pure parsing/projection tests (Phase 4 gate: repository where separable). */
class ChatProjectionTest {

    @Test
    fun `parses iso with microseconds and offset`() {
        val raw = "2026-12-18T01:23:45.123456+00:00"
        val expected = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US)
            .parse("2026-12-18T01:23:45.123+00:00")!!
            .time
        assertEquals(expected, parseIso8601(raw))
    }

    @Test
    fun `parses iso with Z suffix and without fraction`() {
        val expected = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
            .parse("2026-12-18T01:23:45Z")!!
            .time
        assertEquals(expected, parseIso8601("2026-12-18T01:23:45Z"))
        assertEquals(expected, parseIso8601("2026-12-18T01:23:45.000Z"))
    }

    @Test
    fun `parses non-zero offset correctly`() {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("Africa/Lagos") }
        val expected = sdf.parse("2026-12-18T02:30:00+01:00")!!.time
        assertEquals(expected, parseIso8601("2026-12-18T02:30:00+01:00"))
    }

    @Test
    fun `garbage returns null`() {
        assertNull(parseIso8601(""))
        assertNull(parseIso8601("not-a-date"))
        assertNull(parseIso8601("2026-13-45T99:99:99Z"))
    }
}
