package com.arc.app.core.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerAvatarTest {

    private val project = "https://project.supabase.co"

    @Test
    fun `only the project's own avatar bucket is loaded`() {
        val own = "$project/storage/v1/object/public/avatars/user/face.webp"
        assertEquals(own, trustedAvatarUrl(own, project))
        listOf(
            null,
            "",
            "https://tracker.example/pixel.gif",
            "http://project.supabase.co/storage/v1/object/public/avatars/user/face.webp",
            "https://project.supabase.co.evil.example/storage/v1/object/public/avatars/a.png",
            "https://project.supabase.co@evil.example/storage/v1/object/public/avatars/a.png",
            "$project/storage/v1/object/public/other/a.png",
            "$project/storage/v1/object/public/avatars/../other/a.png",
            "file:///data/data/com.arc.app/shared_prefs/arc-auth.xml",
        ).forEach { assertNull(it, trustedAvatarUrl(it, project)) }
    }

    @Test
    fun `initials survive odd names`() {
        assertEquals("AB", initialsOf("amina  yusuf bello"))
        assertEquals("K", initialsOf(" Kano "))
        assertEquals("?", initialsOf("   "))
        assertEquals("\uD83D\uDC51K", initialsOf("\uD83D\uDC51 King"))
    }
}
