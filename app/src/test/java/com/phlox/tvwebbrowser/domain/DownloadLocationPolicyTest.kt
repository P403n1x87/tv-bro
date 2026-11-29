package com.phlox.tvwebbrowser.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * Unit tests for [DownloadLocationPolicy], the pure decision behind the download destination.
 */
class DownloadLocationPolicyTest {
    private val defaultDir: File = createTempDirectory()

    private fun createTempDirectory(): File {
        val dir = File.createTempFile("tvbro-download", ".tmp")
        dir.delete()
        dir.mkdirs()
        return dir
    }

    @Test
    fun anUnsetLocationFallsBackToTheDefaultDirectory() {
        assertEquals(defaultDir, DownloadLocationPolicy.resolveDownloadDirectory(null, { defaultDir }))
    }

    @Test
    fun aBlankLocationFallsBackToTheDefaultDirectory() {
        assertEquals(defaultDir, DownloadLocationPolicy.resolveDownloadDirectory("   ", { defaultDir }))
    }

    @Test
    fun aConfiguredLocationResolvesToThatDirectory() {
        assertEquals(defaultDir, DownloadLocationPolicy.resolveDownloadDirectory(defaultDir.absolutePath, { defaultDir }))
    }

    @Test
    fun aConfiguredLocationThatIsNotADirectoryFallsBackToTheDefault() {
        assertEquals(defaultDir, DownloadLocationPolicy.resolveDownloadDirectory("/tvbro/download/does-not-exist", { defaultDir }))
    }

    @Test
    fun aPickedDocumentTreeLocationIsRecognized() {
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3ADownloads"
        assertEquals(treeUri, DownloadLocationPolicy.resolveDownloadTreeUri(treeUri))
    }

    @Test
    fun aPathLocationIsNotAPickedDocumentTree() {
        assertNull(DownloadLocationPolicy.resolveDownloadTreeUri("/storage/samba/tv-bro"))
        assertNull(DownloadLocationPolicy.resolveDownloadTreeUri(null))
        assertNull(DownloadLocationPolicy.resolveDownloadTreeUri("   "))
    }
}
