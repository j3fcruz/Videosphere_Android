package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.integrity.*
import org.junit.Assert.*
import org.junit.Test

class IntegrityTest {
    private fun bad(m: String): Nothing = throw AssertionError(m)
    private val sha = "a".repeat(64); private val cert = "b".repeat(64)
    private fun json(vararg overrides: Pair<String, String?>): ByteArray {
        val f = linkedMapOf(
            "apkFileName" to "\"app-release.apk\"", "apkSha256" to "\"$sha\"", "apkSizeBytes" to "4163538", "applicationName" to "\"PatronHubDevs VideoSphere\"",
            "buildTimestampUtc" to "\"2026-11-27T05:33:04Z\"", "packageId" to "\"com.patronhubdevs.videosphere\"", "publisher" to "\"PatronHubDevs IT Services\"",
            "releaseChannel" to "\"stable\"", "schemaVersion" to "1", "signatureScheme" to "\"v3\"", "signingCertSha256" to "\"$cert\"", "versionCode" to "4", "versionName" to "\"0.2.0\"",
        )
        overrides.forEach { (k, v) -> if (v == null) f.remove(k) else f[k] = v }
        return f.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }.toByteArray()
    }
    private fun invalid(b: ByteArray) = (ManifestValidator.parse(b) as? ManifestParse.Invalid)?.problems ?: bad("expected invalid")
    private fun valid(b: ByteArray = json()) = (ManifestValidator.parse(b) as? ManifestParse.Valid)?.manifest ?: bad("expected valid: ${(ManifestValidator.parse(b) as ManifestParse.Invalid).problems}")

    @Test fun `valid manifest parses with all 13 fields`() {
        val m = valid(); assertEquals("com.patronhubdevs.videosphere", m.packageId); assertEquals(4L, m.versionCode); assertEquals(4163538L, m.apkSizeBytes)
        assertEquals(13, ManifestValidator.FIELDS.size)
    }
    @Test fun `invalid json is rejected`() { listOf("", "[]", "{", "{\"a\":}", "not json", "{} trailing", "{\"a\":1,}").forEach { assertTrue(it, invalid(it.toByteArray()).isNotEmpty()) } }
    @Test fun `missing and unknown fields are rejected`() {
        assertTrue(invalid(json("versionName" to null)).any { "Missing field: versionName" in it })
        assertTrue(invalid(json() .decodeToString().replace("}", ",\"extra\":\"x\"}").toByteArray()).any { "Unknown field: extra" in it })
    }
    @Test fun `wrong types are rejected`() {
        assertTrue(invalid(json("apkSizeBytes" to "\"123\"")).any { "apkSizeBytes must be an integer" in it })
        assertTrue(invalid(json("versionCode" to "4.5")).isNotEmpty()); assertTrue(invalid(json("versionName" to "7")).any { "must be a string" in it })
        assertTrue(invalid(json("schemaVersion" to "true")).isNotEmpty()); assertTrue(invalid(json("publisher" to "null")).isNotEmpty())
    }
    @Test fun `unsupported schema version is rejected`() { assertTrue(invalid(json("schemaVersion" to "2")).any { "Unsupported schemaVersion" in it }) }
    @Test fun `bad sha256 formats are rejected`() {
        listOf("A".repeat(64), "a".repeat(63), "g".repeat(64), "").forEach { assertTrue(it, invalid(json("apkSha256" to "\"$it\"")).any { p -> "apkSha256" in p }) }
        assertTrue(invalid(json("signingCertSha256" to "\"zz\"")).any { "signingCertSha256" in it })
    }
    @Test fun `field formats are enforced`() {
        assertTrue(invalid(json("publisher" to "\"Someone Else\"")).any { "publisher" in it })
        assertTrue(invalid(json("releaseChannel" to "\"nightly\"")).isNotEmpty())
        assertTrue(invalid(json("buildTimestampUtc" to "\"2026-13-40T25:00:00Z\"")).isNotEmpty())
        assertTrue(invalid(json("buildTimestampUtc" to "\"2026-11-27 05:33:04\"")).isNotEmpty())
        assertNotNull(valid(json("buildTimestampUtc" to "\"2028-02-29T00:00:00Z\"")))
        assertTrue(invalid(json("buildTimestampUtc" to "\"2027-02-29T00:00:00Z\"")).isNotEmpty())
        assertTrue(invalid(json("apkFileName" to "\"../x.apk\"")).isNotEmpty()); assertTrue(invalid(json("apkFileName" to "\"a.zip\"")).isNotEmpty())
        assertTrue(invalid(json("packageId" to "\"nodots\"")).isNotEmpty()); assertTrue(invalid(json("signatureScheme" to "\"v9\"")).isNotEmpty())
        assertTrue(invalid(json("versionCode" to "0")).isNotEmpty()); assertTrue(invalid(json("apkSizeBytes" to "-5")).isNotEmpty())
    }
    @Test fun `duplicate fields and oversize files are rejected`() {
        assertTrue(invalid("{\"a\":\"1\",\"a\":\"2\"}".toByteArray()).any { "duplicate" in it })
        assertTrue(invalid(ByteArray(ManifestValidator.MAX_BYTES + 1) { 'x'.code.toByte() }).any { "larger" in it })
        assertTrue(invalid(byteArrayOf(0xC3.toByte(), 0x28)).any { "UTF-8" in it })
    }
    @Test fun `json escapes are handled and BOM is tolerated`() {
        val b = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + json("applicationName" to "\"Video\\u0053phere \\\"x\\\"\"")
        assertEquals("VideoSphere \"x\"", valid(b).applicationName)
    }

    private val m get() = valid()
    private fun app(id: String = "com.patronhubdevs.videosphere", vc: Long = 4, vn: String = "0.2.0", certs: List<String>? = listOf(cert), hash: String? = sha,
                    size: Long? = 4163538, split: Boolean = false) = InstalledApp(id, "PatronHubDevs VideoSphere", vn, vc, certs, hash, size, split)

    @Test fun `everything matching gives VERIFIED`() { val v = InstalledVerifier.verify(m, app()); assertEquals(Overall.VERIFIED, v.overall); assertEquals(Verification.AUTHENTICITY_NOT_VERIFIED, v.authenticity) }
    @Test fun `package mismatch`() { assertEquals(Overall.APP_ID_MISMATCH, InstalledVerifier.verify(m, app(id = "com.patronhubdevs.videosphere.debug")).overall) }
    @Test fun `version mismatch`() {
        assertEquals(Overall.VERSION_MISMATCH, InstalledVerifier.verify(m, app(vc = 5)).overall); assertEquals(Overall.VERSION_MISMATCH, InstalledVerifier.verify(m, app(vn = "0.2.1")).overall)
    }
    @Test fun `wrong certificate is a signature mismatch even if hash matches`() { assertEquals(Overall.SIGNATURE_MISMATCH, InstalledVerifier.verify(m, app(certs = listOf("c".repeat(64)))).overall) }
    @Test fun `multiple signers never match a single-signer manifest`() { assertEquals(Overall.SIGNATURE_MISMATCH, InstalledVerifier.verify(m, app(certs = listOf(cert, "c".repeat(64)))).overall) }
    @Test fun `modified apk is a hash mismatch`() {
        assertEquals(Overall.HASH_MISMATCH, InstalledVerifier.verify(m, app(hash = "d".repeat(64))).overall)
        assertEquals(Overall.HASH_MISMATCH, InstalledVerifier.verify(m, app(size = 1)).overall)
    }
    @Test fun `unhashable apk is partial and unreadable certificate is incomplete`() {
        val p = InstalledVerifier.verify(m, app(hash = null, size = null)); assertEquals(Overall.PARTIAL, p.overall); assertEquals(Check.NOT_CHECKED, p.apkHash)
        assertEquals(Overall.INCOMPLETE, InstalledVerifier.verify(m, app(certs = null)).overall)
    }
    @Test fun `split installs are never reported as fully verified`() {
        val v = InstalledVerifier.verify(m, app(split = true)); assertEquals(Overall.INCOMPLETE, v.overall); assertTrue(v.notes.any { "split" in it })
    }
    @Test fun `app name difference is informational`() {
        val v = InstalledVerifier.verify(m, app().copy(appLabel = "Other")); assertEquals(Overall.VERIFIED, v.overall); assertFalse(v.nameMatches)
    }
    @Test fun `compatibility check flags a manifest for another app`() {
        assertNull(InstalledVerifier.compatibility(m, "com.patronhubdevs.videosphere")); assertNotNull(InstalledVerifier.compatibility(m, "com.other.app"))
    }
}
