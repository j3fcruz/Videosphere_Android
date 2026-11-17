package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.about.PublisherIdentity
import com.patronhubdevs.videosphere.core.about.ReleaseNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutInfoTest {
    @Test fun `official links are https and well formed`() {
        assertTrue(PublisherIdentity.isSafeHttps(PublisherIdentity.WEBSITE))
        assertTrue(PublisherIdentity.isSafeHttps(PublisherIdentity.PRODUCT_WEBSITE))
        assertEquals("https://patronhubdevs.com", PublisherIdentity.WEBSITE)
        assertEquals("https://videosphere.patronhubdevs.com", PublisherIdentity.PRODUCT_WEBSITE)
    }

    @Test fun `unsafe urls are rejected`() {
        listOf("http://patronhubdevs.com", "javascript:alert(1)", "https://", "https://evil.com@patronhubdevs.com", "https://a b.com", "file:///x", "")
            .forEach { assertFalse(it, PublisherIdentity.isSafeHttps(it)) }
    }

    @Test fun `copyright uses publisher and given year`() {
        assertEquals("© 2026 PatronHubDevs IT Services. All rights reserved.", PublisherIdentity.copyright(2026))
    }

    @Test fun `notes map to the exact version and ignore debug suffix`() {
        assertTrue(ReleaseNotes.forVersion("0.1.1").isNotEmpty())
        assertEquals(ReleaseNotes.forVersion("0.1.1"), ReleaseNotes.forVersion("0.1.1-debug"))
        assertTrue(ReleaseNotes.forVersion("0.1.0").none { it.text.contains("Play after") || it.text.contains("Pressing Play") })
    }

    @Test fun `each version shows only its own notes`() {
        assertTrue(ReleaseNotes.forVersion("0.1.1") != ReleaseNotes.forVersion("0.1.2"))
        assertTrue(ReleaseNotes.forVersion("0.1.1").none { it.text.contains("full screen") })
    }

    @Test fun `unknown or newer version shows nothing`() {
        assertTrue(ReleaseNotes.forVersion("9.9.9").isEmpty())
    }
}
