package com.combustiblelemonlabs.bioshot

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Proves the JVM can host the Robolectric Android runtime before broader tests are added. */
@RunWith(RobolectricTestRunner::class)
class RobolectricSmokeTest {
    @Test
    fun `robolectric runs on the compile SDK`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNotNull(context)
        assertEquals(BuildConfig.COMPILE_SDK, Build.VERSION.SDK_INT)
        assertNotNull(context.filesDir)
    }
}
