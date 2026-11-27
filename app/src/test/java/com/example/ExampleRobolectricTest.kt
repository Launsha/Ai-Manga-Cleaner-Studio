package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CleanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("MangaCleaner", appName)
    }

    @Test
    fun `clean mode configuration is consistent`() {
        assertFalse(CleanMode.BUBBLE_ONLY.usesGeminiOutside)
        assertTrue(CleanMode.BUBBLE_AND_SFX.usesGeminiOutside)
        assertTrue(CleanMode.ALL_TEXT.usesGeminiOutside)
        assertEquals(CleanMode.BUBBLE_ONLY, CleanMode.fromName("UNKNOWN"))
    }
}
