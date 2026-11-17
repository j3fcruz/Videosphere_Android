package com.patronhubdevs.videosphere.core.security

/**
 * Allow-list for playback URIs that arrive from outside the app (VIEW / SEND intents) or reach the engine as a raw
 * URI. Pure Kotlin so it is unit-testable on the JVM; the Android layer adds symlink canonicalisation for file://.
 *
 * Accepted:
 *  - `content://<authority>/...`  (MediaStore, SAF, other apps' providers; access is enforced by Android URI grants)
 *  - `file:///storage/...` and `file:///sdcard/...` without `..` segments (shared storage only; never app-private
 *    `/data/...`, `/proc/...`, `/system/...`)
 * Everything else (http, https, rtsp, smb, ftp, data, intent, android.resource, vault, unknown) is rejected, so the
 * native demuxers never see attacker-chosen network or private-path inputs.
 */
object UriPolicy {
    const val MAX_LENGTH = 2048
    private val FILE_ROOTS = listOf("/storage/", "/sdcard/")
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.\\-]*$")

    sealed interface Decision {
        data object Allowed : Decision
        data class Rejected(val reason: String) : Decision
    }

    val Decision.isAllowed: Boolean get() = this is Decision.Allowed

    fun evaluate(uri: String?): Decision {
        if (uri.isNullOrEmpty()) return reject("empty URI")
        if (uri.length > MAX_LENGTH) return reject("URI too long")
        if (uri.any { it.code < 0x20 || it.code == 0x7f || it == ' ' }) return reject("control or whitespace character")
        val colon = uri.indexOf(':')
        if (colon <= 0) return reject("no scheme")
        val scheme = uri.substring(0, colon)
        if (!SCHEME.matches(scheme)) return reject("malformed scheme")
        return when (scheme.lowercase()) {
            "content" -> content(uri.substring(colon + 1))
            "file" -> file(uri.substring(colon + 1))
            else -> reject("unsupported scheme '${scheme.lowercase()}'")
        }
    }

    /** Authority must be present and must not smuggle user-info (`content://a@b/...`). */
    private fun content(rest: String): Decision {
        if (!rest.startsWith("//")) return reject("content URI without authority")
        val afterSlashes = rest.substring(2)
        val end = afterSlashes.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) afterSlashes.length else it }
        val authority = afterSlashes.substring(0, end)
        if (authority.isEmpty()) return reject("empty authority")
        if ('@' in authority) return reject("user-info in authority")
        if ('%' in authority) return reject("escaped authority")
        return Decision.Allowed
    }

    private fun file(rest: String): Decision {
        if (!rest.startsWith("//")) return reject("file URI must use file://")
        val afterSlashes = rest.substring(2)
        val pathStart = afterSlashes.indexOf('/')
        if (pathStart < 0) return reject("file URI without path")
        val host = afterSlashes.substring(0, pathStart)
        if (host.isNotEmpty() && host != "localhost") return reject("file URI with remote host")
        val rawPath = afterSlashes.substring(pathStart).substringBefore('?').substringBefore('#')
        val path = percentDecode(rawPath) ?: return reject("invalid percent-encoding in path")
        if ('\u0000' in path) return reject("NUL in path")
        if (path.endsWith("/")) return reject("directory path")
        if (path.split('/').any { it == ".." }) return reject("path traversal")
        if (FILE_ROOTS.none { path.startsWith(it) }) return reject("path outside shared storage")
        return Decision.Allowed
    }

    /** Public for the Android layer, which re-checks the canonical (symlink-resolved) path. */
    fun evaluateFilePath(canonicalPath: String): Decision {
        if (canonicalPath.split('/').any { it == ".." }) return reject("path traversal")
        return if (FILE_ROOTS.any { canonicalPath.startsWith(it) }) Decision.Allowed else reject("path outside shared storage")
    }

    private fun reject(reason: String) = Decision.Rejected(reason)

    /** Strict UTF-8 percent-decoder; returns null for a malformed escape or invalid UTF-8. */
    fun percentDecode(s: String): String? {
        val out = java.io.ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '%') {
                if (i + 2 >= s.length) return null
                val h = Character.digit(s[i + 1], 16)
                val l = Character.digit(s[i + 2], 16)
                if (h < 0 || l < 0) return null
                out.write(h * 16 + l)
                i += 3
            } else {
                var j = i
                while (j < s.length && s[j] != '%') j++
                out.write(s.substring(i, j).toByteArray(Charsets.UTF_8))
                i = j
            }
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        return try {
            decoder.decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            null
        }
    }
}
