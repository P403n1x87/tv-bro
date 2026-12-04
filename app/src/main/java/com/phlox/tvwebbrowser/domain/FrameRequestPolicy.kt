package com.phlox.tvwebbrowser.domain

/**
 * Decides which 403 responses are worth acting on.
 *
 * Android WebView injects `X-Requested-With: <application id>` on every request and modern
 * providers no longer let apps suppress it, so some sites answer embedded players with 403
 * ("this is an app, not a browser"). The app can only re-fetch a deliberately chosen subset of
 * requests without that header, and only for sites already known to answer 403.
 *
 * Kept free of Android types so it is unit-tested with plain JUnit.
 */
object FrameRequestPolicy {
    /** Document navigation MIME fragment. XHR/fetch and media requests do not send it. */
    private const val HTML_MIME = "text/html"

    /**
     * True when [request] is a child-frame HTML document navigation — the one that shows a
     * player embed. Main frames keep the normal WebView path (they carry the URL bar, history
     * and cookies), and everything that is not a GET HTML document keeps it too, so the retry
     * never runs scripts, uploads or media through the app's HTTP stack.
     */
    fun isRetryableDocumentRequest(
        isForMainFrame: Boolean,
        method: String,
        scheme: String?,
        accept: String?,
    ): Boolean {
        if (isForMainFrame) return false
        if (!method.equals("GET", ignoreCase = true)) return false
        if (scheme != "http" && scheme != "https") return false
        return accept?.contains(HTML_MIME, ignoreCase = true) == true
    }

    /** The site a URL belongs to, as its registrable domain. */
    fun siteOf(url: String?): String? = SiteDomains.domainFromUrl(url)
}
