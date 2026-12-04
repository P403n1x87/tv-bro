package com.phlox.tvwebbrowser.webengine.webview

import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit

/**
 * Re-fetches a request in the app's HTTP stack, without the `X-Requested-With` header Android
 * WebView injects on every request.
 *
 * Modern WebView always adds that header and ignores
 * `WebSettingsCompat.setRequestedWithHeaderOriginAllowList` (the opt-in it controlled was
 * reverted), so a site that rejects WebView clients with 403 can never load inside the WebView
 * itself. The app can, however, fetch the same request over OkHttp — which does not add the
 * header — and hand the response to the WebView. This happens for requests whose URL belongs to
 * a site the app learned to be blocked (see `FrameRetryRegistry`): the iframe document that
 * got the 403, and the resources the player loads from the same site.
 *
 * Cookies stay in the platform jar in both directions, so the frame sees the same session it
 * would with a normal navigation. Redirects are followed here; the WebView keeps the requested
 * URL as the document URL, which is what relative URLs in the page resolve against.
 */
class FrameRequestProxy(
    private val cookieManager: CookieManager = CookieManager.getInstance(),
    private val client: OkHttpClient = sharedClient,
) {
    companion object {
        private const val TAG = "FrameRequestProxy"

        /** Anything bigger is not a document or subresource a player needs; falls back. */
        private const val MAX_DOCUMENT_BYTES = 64L * 1024 * 1024

        /** Response headers that describe the transferred bytes, not the document. */
        private val TRANSPORT_HEADERS =
            setOf("content-encoding", "content-length", "transfer-encoding", "connection", "keep-alive")

        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient
                .Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }
    }

    /** The proxied response, or null when the request should keep the normal WebView path. */
    fun fetch(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        return try {
            val builder = Request.Builder().url(url).get()
            val requestHeaders = request.requestHeaders ?: emptyMap()
            requestHeaders.forEach { (name, value) ->
                if (!name.equals("X-Requested-With", ignoreCase = true) &&
                    !name.equals("Accept-Encoding", ignoreCase = true)
                ) {
                    try {
                        builder.header(name, value)
                    } catch (_: IllegalArgumentException) {
                        // OkHttp refuses a few transport-level headers; the WebView set the rest.
                    }
                }
            }
            cookieManager.getCookie(url)?.let { builder.header("Cookie", it) }

            client.newCall(builder.build()).execute().use { response ->
                val body = response.body ?: return null
                if (!response.isSuccessful) return null
                if (body.contentLength() > MAX_DOCUMENT_BYTES) return null
                val bytes = body.bytes()
                if (bytes.size > MAX_DOCUMENT_BYTES) return null

                // The WebView is not involved in this exchange, so persist the session cookies
                // it would normally have stored for the frame's origin.
                val finalUrl = response.request.url.toString()
                response.headers("Set-Cookie").forEach { cookieManager.setCookie(finalUrl, it) }

                val mediaType = body.contentType()
                Log.d(TAG, "served ${response.code} (${bytes.size} B) for $url")
                WebResourceResponse(
                    mediaType?.type?.let { type -> "$type/${mediaType.subtype}" } ?: "text/html",
                    mediaType?.charset()?.name(),
                    response.code,
                    response.message,
                    responseHeaders(response.headers),
                    ByteArrayInputStream(bytes),
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "retry failed for $url", e)
            null
        }
    }

    private fun responseHeaders(headers: Headers): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (index in 0 until headers.size) {
            val name = headers.name(index)
            if (name.lowercase() in TRANSPORT_HEADERS) continue
            result[name] = headers.value(index)
        }
        return result
    }
}
