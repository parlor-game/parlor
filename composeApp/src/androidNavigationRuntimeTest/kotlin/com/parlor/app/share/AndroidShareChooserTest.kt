package com.parlor.app.share

import android.content.Intent
import android.os.Build
import android.test.InstrumentationTestCase
import com.parlor.app.shell.results.PublicSharePayload

@Suppress("DEPRECATION") // The debug runtime suite uses the platform instrumentation runner.
class AndroidShareChooserTest : InstrumentationTestCase() {
    fun testChooserWrapsOnlyVerifiedPlainText() {
        val payload = checkNotNull(PublicSharePayload.fromLocalizedLines(listOf("Party Night summary", "Matches completed 3")))
        val chooser = createShareChooser(payload, "Share summary")
        val send = checkNotNull(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            },
        )
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals("Share summary", chooser.getCharSequenceExtra(Intent.EXTRA_TITLE))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals(setOf(Intent.EXTRA_TEXT), send.extras?.keySet())
        assertEquals(payload.text, send.getStringExtra(Intent.EXTRA_TEXT))
        assertNull(send.data)
        assertNull(send.clipData)
    }
}
