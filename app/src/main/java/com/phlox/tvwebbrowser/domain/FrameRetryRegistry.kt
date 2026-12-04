package com.phlox.tvwebbrowser.domain

/**
 * Process-wide memory of sites whose requests the Android WebView's `X-Requested-With` app
 * header makes fail with 403.
 *
 * Once a site is known, every subsequent request to it is served by the app without that
 * header (see `FrameRequestProxy`); the first hit is what triggers the learning and, for
 * iframe documents, the frame reload. Entries are session-scoped: the next app start
 * re-learns a site on its first 403, so a site that stops blocking is never proxied for
 * longer than it has to be.
 */
class FrameRetryRegistry {
    private val sites = HashSet<String>()

    /**
     * Records [url] as blocked and returns its site when this is the first 403 for it, or null
     * when the site was already known (a second 403 for the same site must not retrigger a
     * reload, or a permanently broken embed would loop).
     */
    @Synchronized
    fun registerBlocked(url: String?): String? {
        val site = FrameRequestPolicy.siteOf(url) ?: return null
        return if (sites.add(site)) site else null
    }

    /** True when at least one site is known to be blocked. */
    @Synchronized
    fun hasBlocked(): Boolean = sites.isNotEmpty()

    @Synchronized
    fun isBlocked(url: String?): Boolean = FrameRequestPolicy.siteOf(url)?.let { it in sites } == true

    @Synchronized
    fun clear() {
        sites.clear()
    }
}
