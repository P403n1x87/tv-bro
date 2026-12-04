package com.phlox.tvwebbrowser.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [FrameRetryRegistry], the memory of sites that reject the WebView's app header.
 */
class FrameRetryRegistryTest {
    @Test
    fun theFirst403RegistersTheSite() {
        val registry = FrameRetryRegistry()
        assertEquals("dyntrack.net", registry.registerBlocked("https://abc.dyntrack.net/e/x"))
    }

    @Test
    fun aSiteIsOnlyRegisteredOnce() {
        val registry = FrameRetryRegistry()
        registry.registerBlocked("https://abc.dyntrack.net/e/x")
        assertNull(registry.registerBlocked("https://other.dyntrack.net/e/y"))
        assertEquals("example.com", registry.registerBlocked("https://example.com/e/x"))
    }

    @Test
    fun blockedCoversEveryUrlOfTheSite() {
        val registry = FrameRetryRegistry()
        registry.registerBlocked("https://abc.dyntrack.net/e/x")
        assertTrue(registry.isBlocked("https://zzz.dyntrack.net/e/y"))
        assertTrue(registry.isBlocked("https://dyntrack.net/e/x"))
        assertFalse(registry.isBlocked("https://example.com/e/x"))
        assertFalse(registry.isBlocked(null))
    }

    @Test
    fun hasBlockedReflectsTheRegisteredSites() {
        val registry = FrameRetryRegistry()
        assertFalse(registry.hasBlocked())
        registry.registerBlocked("https://abc.dyntrack.net/e/x")
        assertTrue(registry.hasBlocked())
        registry.clear()
        assertFalse(registry.hasBlocked())
    }
}
