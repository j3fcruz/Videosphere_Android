package com.patronhubdevs.videosphere.player

import android.net.Uri
import com.patronhubdevs.videosphere.core.security.UriPolicy
import java.io.File

/**
 * Boundary check for URIs arriving from other apps. Combines the pure [UriPolicy] allow-list with symlink
 * canonicalisation for file:// (a link inside /sdcard pointing at app-private storage is rejected).
 */
object UriGuard {
    /** Returns the URI if it may be played, or null. [onRejected] receives a short reason for diagnostics. */
    fun validate(uri: Uri?, onRejected: (String) -> Unit = {}): Uri? {
        if (uri == null) { onRejected("no URI"); return null }
        val text = uri.toString()
        when (val d = UriPolicy.evaluate(text)) {
            is UriPolicy.Decision.Rejected -> { onRejected(d.reason); return null }
            UriPolicy.Decision.Allowed -> Unit
        }
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path
            val canonical = try { path?.let { File(it).canonicalPath } } catch (_: Exception) { null }
            if (canonical == null) { onRejected("unresolvable file path"); return null }
            val d = UriPolicy.evaluateFilePath(canonical)
            if (d is UriPolicy.Decision.Rejected) { onRejected(d.reason); return null }
        }
        return uri
    }
}
