package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.security.UriPolicy
import com.patronhubdevs.videosphere.core.security.UriPolicy.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UriPolicyTest {
    private fun allowed(u: String?) = assertEquals("expected ALLOWED: $u", Decision.Allowed, UriPolicy.evaluate(u))
    private fun rejected(u: String?) = assertTrue("expected REJECTED: $u", UriPolicy.evaluate(u) is Decision.Rejected)

    @Test fun `MediaStore and SAF content uris are accepted`() {
        allowed("content://media/external/video/media/1234")
        allowed("content://media/external_primary/video/media/1234")
        allowed("content://com.android.externalstorage.documents/tree/primary%3AMovies/document/primary%3AMovies%2Fa.mkv")
        allowed("content://com.example.files/video.mp4?token=1#x")
        allowed("CONTENT://media/external/video/media/9") // scheme is case-insensitive
    }

    @Test fun `file uris inside shared storage are accepted`() {
        allowed("file:///storage/emulated/0/Movies/a.mp4")
        allowed("file:///sdcard/Movies/a%20b.mp4")
        allowed("file://localhost/storage/1234-ABCD/clip.mkv")
        allowed("file:///storage/emulated/0/Android/data/com.patronhubdevs.videosphere.debug/files/samples/mp4_h264_aac.mp4")
    }

    @Test fun `network and other schemes are rejected`() {
        for (s in listOf("http", "https", "rtsp", "rtmp", "smb", "ftp", "sftp", "udp", "mms", "data", "intent",
            "android.resource", "javascript", "vault", "fd", "cd", "dvd", "dshow", "unknown")) {
            rejected("$s://example.com/video.mp4")
        }
        rejected("vault:123e4567-e89b-12d3-a456-426614174000")
    }

    @Test fun `app private and system file paths are rejected`() {
        rejected("file:///data/data/com.patronhubdevs.videosphere/files/vault/key.bin")
        rejected("file:///data/user/0/com.patronhubdevs.videosphere/databases/videosphere.db")
        rejected("file:///proc/self/maps")
        rejected("file:///system/bin/sh")
        rejected("file:///etc/hosts")
        rejected("file:///")
    }

    @Test fun `path traversal is rejected including encoded forms`() {
        rejected("file:///storage/emulated/0/../../../data/data/x/files/vault/key.bin")
        rejected("file:///sdcard/%2e%2e/%2e%2e/data/data/x")
        rejected("file:///sdcard/%2E%2E/data")
        rejected("file:///storage/emulated/0/Movies/")
    }

    @Test fun `malformed uris are rejected`() {
        rejected(null)
        rejected("")
        rejected("   ")
        rejected("no-scheme-at-all")
        rejected(":///x")
        rejected("1http://x/y")
        rejected("content:/media/x")           // missing authority slashes
        rejected("content:///media/x")         // empty authority
        rejected("content://user@evil/x")      // user-info smuggling
        rejected("content://me%64ia/x")        // escaped authority
        rejected("file:/storage/x")            // not file://
        rejected("file://evil.example.com/storage/x")
        rejected("file:///storage/emulated/0/a\u0000.mp4")
        rejected("file:///storage/emulated/0/a%00.mp4")
        rejected("file:///storage/emulated/0/a%zz.mp4")
        rejected("file:///storage/emulated/0/a%2")
        rejected("file:///storage/emulated/0/a%ff%fe.mp4") // invalid UTF-8
        rejected("content://media/x\nHost: y")
        rejected("content://media/x y")
        rejected("content://media/" + "a".repeat(UriPolicy.MAX_LENGTH))
    }

    @Test fun `canonical path check used after symlink resolution`() {
        assertEquals(Decision.Allowed, UriPolicy.evaluateFilePath("/storage/emulated/0/Movies/a.mp4"))
        assertTrue(UriPolicy.evaluateFilePath("/data/user/0/com.x/files/vault/k") is Decision.Rejected)
        assertTrue(UriPolicy.evaluateFilePath("/storage/emulated/0/../x") is Decision.Rejected)
    }

    @Test fun `percent decoder`() {
        assertEquals("a b/ü", UriPolicy.percentDecode("a%20b/%C3%BC"))
        assertNull(UriPolicy.percentDecode("%"))
        assertNull(UriPolicy.percentDecode("%4"))
        assertNull(UriPolicy.percentDecode("%G1"))
        assertEquals("plain", UriPolicy.percentDecode("plain"))
    }
}
