package com.arc.app.core.data

import androidx.test.core.app.ApplicationProvider
import io.ktor.client.HttpClientEngineContainer
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.ServiceLoader

/**
 * Regression guard for the Tournaments-tab crash (2026-12-17):
 * the shipped APK had no Ktor HTTP engine on the runtime classpath, so
 * createSupabaseClient() threw "Failed to find HTTP client engine implementation"
 * at Hilt provide time — the first screen injecting SupabaseClient died.
 *
 * Runs under Robolectric so Auth's default session settings get an Android
 * Context (manifest initializers run), matching on-device behaviour.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SupabaseClientCreationTest {

    @Test
    fun `supabase client constructs with shipped configuration`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val client = SupabaseModule.provideSupabaseClient(context)
        assertNotNull("client must be non-null", client)
    }

    @Test
    fun `ktor engine is discoverable on the classpath`() {
        val containers = ServiceLoader.load(HttpClientEngineContainer::class.java).toList()
        assertTrue(
            "expected an HTTP client engine (OkHttp) on the runtime classpath, found: " +
                containers.map { it::class.java.name },
            containers.isNotEmpty(),
        )
    }
}
