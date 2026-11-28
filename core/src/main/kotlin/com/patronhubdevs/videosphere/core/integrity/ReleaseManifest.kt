package com.patronhubdevs.videosphere.core.integrity

/** PatronHubDevs APK Integrity Manifest, schema v1: exactly these 13 fields, no more, no less. */
data class ReleaseManifest(
    val apkFileName: String,
    val apkSha256: String,
    val apkSizeBytes: Long,
    val applicationName: String,
    val buildTimestampUtc: String,
    val packageId: String,
    val publisher: String,
    val releaseChannel: String,
    val schemaVersion: Int,
    val signatureScheme: String,
    val signingCertSha256: String,
    val versionCode: Long,
    val versionName: String,
)

sealed interface ManifestParse {
    data class Valid(val manifest: ReleaseManifest) : ManifestParse
    /** [problems] are user-displayable and never include more than a field name and a short reason. */
    data class Invalid(val problems: List<String>) : ManifestParse
}

/**
 * Strict, dependency-free validator for schema v1. Syntax validity only: a valid manifest proves nothing about who issued it
 * (see [InstalledVerifier] and INTEGRITY.md: authenticity is a separate question).
 */
object ManifestValidator {
    const val PUBLISHER = "PatronHubDevs IT Services"
    const val MAX_BYTES = 64 * 1024
    val FIELDS: Set<String> = setOf(
        "apkFileName", "apkSha256", "apkSizeBytes", "applicationName", "buildTimestampUtc", "packageId", "publisher",
        "releaseChannel", "schemaVersion", "signatureScheme", "signingCertSha256", "versionCode", "versionName",
    )
    private val CHANNELS = setOf("stable", "beta", "internal")
    private val SCHEMES = setOf("v1", "v2", "v3", "v3.1", "v4")
    private val HEX64 = Regex("^[0-9a-f]{64}$")
    private val TS = Regex("^(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}):(\\d{2})Z$")
    private val PKG = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun parse(bytes: ByteArray): ManifestParse {
        if (bytes.size > MAX_BYTES) return ManifestParse.Invalid(listOf("File is larger than ${MAX_BYTES / 1024} KiB."))
        val text = try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString().removePrefix("﻿")
        } catch (_: Exception) { return ManifestParse.Invalid(listOf("File is not valid UTF-8 text.")) }
        val obj = try { StrictJson.parseObject(text) } catch (e: StrictJson.JsonError) { return ManifestParse.Invalid(listOf("Not valid JSON: ${e.message}")) }
        return validate(obj)
    }

    fun validate(o: Map<String, Any>): ManifestParse {
        val p = mutableListOf<String>()
        (o.keys - FIELDS).sorted().forEach { p += "Unknown field: ${it.take(40)}" }
        (FIELDS - o.keys).sorted().forEach { p += "Missing field: $it" }
        fun str(k: String): String? = (o[k] as? String).also { if (k in o && it == null) p += "$k must be a string" }
        fun int(k: String): Long? = (o[k] as? Long).also { if (k in o && it == null) p += "$k must be an integer" }

        val apkFileName = str("apkFileName"); val apkSha = str("apkSha256"); val size = int("apkSizeBytes")
        val appName = str("applicationName"); val ts = str("buildTimestampUtc"); val pkg = str("packageId")
        val pub = str("publisher"); val chan = str("releaseChannel"); val schema = int("schemaVersion")
        val scheme = str("signatureScheme"); val cert = str("signingCertSha256"); val vc = int("versionCode"); val vn = str("versionName")

        if (schema != null && schema != 1L) p += "Unsupported schemaVersion $schema (this app supports 1)"
        apkFileName?.let { if (it.isEmpty() || it.length > 255 || '/' in it || '\\' in it || ".." in it || !it.endsWith(".apk")) p += "apkFileName must be a plain file name ending in .apk" }
        apkSha?.let { if (!HEX64.matches(it)) p += "apkSha256 must be 64 lowercase hex characters" }
        size?.let { if (it <= 0) p += "apkSizeBytes must be positive" }
        appName?.let { if (it.isBlank() || it.length > 100) p += "applicationName must be 1-100 characters" }
        ts?.let { if (!validTimestamp(it)) p += "buildTimestampUtc must be a UTC time like 2026-11-27T05:33:04Z" }
        pkg?.let { if (it.length > 255 || !PKG.matches(it)) p += "packageId is not a valid Android package name" }
        pub?.let { if (it != PUBLISHER) p += "publisher must be \"$PUBLISHER\"" }
        chan?.let { if (it !in CHANNELS) p += "releaseChannel must be stable, beta or internal" }
        scheme?.let { if (it !in SCHEMES) p += "signatureScheme must be one of ${SCHEMES.joinToString()}" }
        cert?.let { if (!HEX64.matches(it)) p += "signingCertSha256 must be 64 lowercase hex characters" }
        vc?.let { if (it < 1 || it > Int.MAX_VALUE) p += "versionCode must be between 1 and ${Int.MAX_VALUE}" }
        vn?.let { if (it.isBlank() || it.length > 100) p += "versionName must be 1-100 characters" }

        if (p.isNotEmpty()) return ManifestParse.Invalid(p)
        return ManifestParse.Valid(ReleaseManifest(apkFileName!!, apkSha!!, size!!, appName!!, ts!!, pkg!!, pub!!, chan!!, schema!!.toInt(), scheme!!, cert!!, vc!!, vn!!))
    }

    private fun validTimestamp(s: String): Boolean {
        val v = (TS.matchEntire(s) ?: return false).groupValues.drop(1).map { it.toInt() }
        val y = v[0]; val mo = v[1]; val d = v[2]; val h = v[3]; val mi = v[4]; val se = v[5]
        val leap = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
        val dim = intArrayOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        return y in 2000..2999 && mo in 1..12 && d in 1..dim[mo - 1] && h in 0..23 && mi in 0..59 && se in 0..59
    }
}

/** Minimal strict JSON object reader: flat objects of strings and integers only; duplicates, nesting, floats, bool, null rejected. */
object StrictJson {
    class JsonError(msg: String) : Exception(msg)

    fun parseObject(s: String): Map<String, Any> = Reader(s).run {
        ws(); expect('{'); val m = linkedMapOf<String, Any>(); ws()
        if (peek() == '}') { i++ } else while (true) {
            ws(); val k = string(); ws(); expect(':'); ws()
            val v: Any = when (val c = peek()) { '"' -> string(); '-', in '0'..'9' -> integer(); else -> fail("unsupported value starting with '${printable(c)}' (only strings and integers are allowed)") }
            if (m.put(k, v) != null) fail("duplicate field \"${k.take(40)}\"")
            ws()
            when (val c = next()) { ',' -> continue; '}' -> break; else -> fail("expected ',' or '}' but found '${printable(c)}'") }
        }
        ws(); if (i != s.length) fail("unexpected text after the closing brace")
        m
    }

    private fun printable(c: Char?) = if (c == null) "end of file" else if (c.code in 32..126) c.toString() else "?"

    private class Reader(val s: String) {
        var i = 0
        fun fail(m: String): Nothing = throw JsonError("$m (position $i)")
        fun peek(): Char? = s.getOrNull(i)
        fun next(): Char? = s.getOrNull(i)?.also { i++ }
        fun ws() { while (i < s.length && s[i] in " \t\r\n") i++ }
        fun expect(c: Char) { if (next() != c) { i--; fail("expected '$c'") } }
        fun integer(): Long {
            val st = i; if (peek() == '-') i++
            val d0 = i; while (peek()?.let { it in '0'..'9' } == true) i++
            if (i == d0) fail("invalid number")
            if (s[d0] == '0' && i - d0 > 1) fail("leading zeros are not allowed")
            if (peek() == '.' || peek() == 'e' || peek() == 'E') fail("only whole numbers are allowed")
            return s.substring(st, i).toLongOrNull() ?: fail("number out of range")
        }
        fun string(): String {
            expect('"'); val sb = StringBuilder()
            while (true) {
                val c = next() ?: fail("unterminated string")
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> when (val e = next() ?: fail("unterminated escape")) {
                        '"', '\\', '/' -> sb.append(e); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                        'u' -> { if (i + 4 > s.length) fail("bad \\u escape"); sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("bad \\u escape")); i += 4 }
                        else -> fail("bad escape")
                    }
                    c.code < 0x20 -> fail("control character in string")
                    else -> sb.append(c)
                }
            }
        }
    }
}
