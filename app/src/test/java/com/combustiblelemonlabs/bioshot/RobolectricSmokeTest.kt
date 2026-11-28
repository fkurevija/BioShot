package com.combustiblelemonlabs.bioshot

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Proves the JVM can host the Robolectric Android runtime before broader tests are added. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RobolectricSmokeTest {
    @Test
    fun `robolectric provides a real android context at sdk 35`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNotNull(context)
        assertEquals(35, Build.VERSION.SDK_INT)
        assertNotNull(context.filesDir)
    }
}
