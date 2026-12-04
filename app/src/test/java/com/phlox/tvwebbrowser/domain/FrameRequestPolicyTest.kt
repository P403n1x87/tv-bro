package com.phlox.tvwebbrowser.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [FrameRequestPolicy], the gate that decides which 403s are worth retrying.
 */
class FrameRequestPolicyTest {
    @Test
    fun onlyChildFramesGetHtmlDocuments() {
        assertFalse(FrameRequestPolicy.isRetryableDocumentRequest(true, "GET", "http", "text/html,application/xhtml+xml"))
        assertFalse(FrameRequestPolicy.isRetryableDocumentRequest(false, "POST", "http", "text/html"))
        assertFalse(FrameRequestPolicy.isRetryableDocumentRequest(false, "GET", "ftp", "text/html"))
        assertFalse(FrameRequestPolicy.isRetryableDocumentRequest(false, "GET", "http", "application/json"))
        assertFalse(FrameRequestPolicy.isRetryableDocumentRequest(false, "GET", "http", null))
    }

    @Test
    fun aChildFrameHtmlDocumentIsRetryable() {
        assertTrue(
            FrameRequestPolicy.isRetryableDocumentRequest(false, "GET", "http", "text/html,application/xhtml+xml"),
        )
        assertTrue(
            FrameRequestPolicy.isRetryableDocumentRequest(false, "GET", "https", "text/html"),
        )
    }

    @Test
    fun theSiteOfAUrlIsItsRegistrableDomain() {
        assertEquals("dyntrack.net", FrameRequestPolicy.siteOf("https://abc.dyntrack.net/e/x"))
        assertEquals("example.com", FrameRequestPolicy.siteOf("https://a.b.example.com/x"))
        assertEquals(null, FrameRequestPolicy.siteOf(null))
        assertEquals(null, FrameRequestPolicy.siteOf("not a url"))
    }
}
