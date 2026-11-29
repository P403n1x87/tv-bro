package com.phlox.tvwebbrowser.domain

import android.net.Uri
import java.io.File

/**
 * Pure decision logic for the download destination: the user-configured location when it holds one
 * or the platform default public downloads directory.
 *
 * Kept out of the views so it can be unit-tested with plain JUnit; reading the filesystem stays
 * with the caller. A configured location is either an absolute directory path or a document tree
 * Uri string (`content://…`) handed back by the system's directory picker — the latter is how a
 * mounted folder that is not the primary public downloads dir (e.g. a samba share) becomes
 * selectable.
 */
object DownloadLocationPolicy {
    /**
     * The directory a new download is written to: the configured location when it is set and points
     * at an existing directory, else the platform default.
     */
    fun resolveDownloadDirectory(
        configuredLocation: String?,
        defaultDirectory: () -> File,
    ): File {
        val location = configuredLocation?.trim()?.takeIf { it.isNotEmpty() } ?: return defaultDirectory()
        return File(location).takeIf { it.exists() } ?: defaultDirectory()
    }

    /**
     * The picked document tree a custom download location lives in, as a content Uri string, or
     * null when the default location is in use.
     */
    fun resolveDownloadTreeUri(configuredLocation: String?): String? =
        configuredLocation
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it.startsWith("content://", ignoreCase = true) }

    /**
     * The configured location as a human-readable string: a document tree Uri's percent-encoding
     * is decoded, while plain paths are kept as they are.
     */
    fun resolveDownloadLocationDisplay(configuredLocation: String?): String? {
        val location = configuredLocation?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (location.startsWith("content://", ignoreCase = true)) {
            Uri.decode(location)
        } else {
            location
        }
    }
}
