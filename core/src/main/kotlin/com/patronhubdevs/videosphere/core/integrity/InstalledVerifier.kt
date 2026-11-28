package com.patronhubdevs.videosphere.core.integrity

enum class Check { MATCH, MISMATCH, NOT_CHECKED }

/** Facts read from the running device. [baseApkSha256] is null when the APK could not be hashed ([hashError] says why). */
data class InstalledApp(
    val packageId: String,
    val appLabel: String?,
    val versionName: String?,
    val versionCode: Long,
    /** SHA-256 (lowercase hex) of each current signing certificate; null if they could not be read. */
    val signingCertSha256: List<String>?,
    val baseApkSha256: String?,
    val baseApkSizeBytes: Long?,
    val hasSplitApks: Boolean,
    val hashError: String? = null,
)

enum class Overall(val title: String) {
    VERIFIED("VERIFIED — HASH AND SIGNATURE MATCH"),
    PARTIAL("PARTIALLY VERIFIED — APK HASH NOT VERIFIED"),
    APP_ID_MISMATCH("APPLICATION ID MISMATCH"),
    VERSION_MISMATCH("VERSION MISMATCH"),
    SIGNATURE_MISMATCH("SIGNATURE MISMATCH"),
    HASH_MISMATCH("HASH MISMATCH"),
    INCOMPLETE("INCOMPLETE VERIFICATION"),
}

data class Verification(
    val appId: Check, val version: Check, val signature: Check, val apkHash: Check, val size: Check,
    /** Informational only: the label can be localized, so it never decides the result. */
    val nameMatches: Boolean,
    val overall: Overall,
    val notes: List<String>,
) {
    /** Always shown: this app cannot establish who issued a manifest. */
    val authenticity = AUTHENTICITY_NOT_VERIFIED
    companion object { const val AUTHENTICITY_NOT_VERIFIED = "MANIFEST AUTHENTICITY NOT VERIFIED" }
}

object InstalledVerifier {
    /** Priority of failures: application id, version, signature, hash. A passing result needs every check to run and match. */
    fun verify(m: ReleaseManifest, a: InstalledApp): Verification {
        val notes = mutableListOf<String>()
        val appId = if (a.packageId == m.packageId) Check.MATCH else Check.MISMATCH
        val version = if (a.versionCode == m.versionCode && a.versionName == m.versionName) Check.MATCH else Check.MISMATCH
        val sig = when {
            a.signingCertSha256 == null -> Check.NOT_CHECKED
            a.signingCertSha256.size == 1 && a.signingCertSha256[0] == m.signingCertSha256 -> Check.MATCH
            else -> Check.MISMATCH
        }
        if (a.signingCertSha256 == null) notes += "The installed signing certificate could not be read."
        else if (a.signingCertSha256.size > 1) notes += "The app reports ${a.signingCertSha256.size} signing certificates; a single-signer manifest cannot match."
        val hash = when {
            a.baseApkSha256 == null -> Check.NOT_CHECKED
            a.baseApkSha256 == m.apkSha256 -> Check.MATCH
            else -> Check.MISMATCH
        }
        val size = when {
            a.baseApkSizeBytes == null -> Check.NOT_CHECKED
            a.baseApkSizeBytes == m.apkSizeBytes -> Check.MATCH
            else -> Check.MISMATCH
        }
        if (a.baseApkSha256 == null) notes += "The installed APK could not be hashed${a.hashError?.let { ": $it" } ?: ""}."
        if (hash == Check.MISMATCH || size == Check.MISMATCH)
            notes += "A hash or size difference is not proof of tampering: the installed APK can differ from the file you downloaded (split delivery, store re-signing or installer changes). It does mean this install is not byte-identical to the manifest's APK."
        if (a.hasSplitApks) notes += "This app is installed as split APKs. A single-APK manifest covers only one file, so the installation is not completely verified."
        val name = a.appLabel == m.applicationName
        if (!name) notes += "App name differs (installed \"${a.appLabel}\", manifest \"${m.applicationName}\"). Informational only."

        val overall = when {
            appId == Check.MISMATCH -> Overall.APP_ID_MISMATCH
            version == Check.MISMATCH -> Overall.VERSION_MISMATCH
            sig == Check.MISMATCH -> Overall.SIGNATURE_MISMATCH
            hash == Check.MISMATCH || size == Check.MISMATCH -> Overall.HASH_MISMATCH
            sig == Check.NOT_CHECKED -> Overall.INCOMPLETE
            a.hasSplitApks -> Overall.INCOMPLETE
            hash == Check.NOT_CHECKED || size == Check.NOT_CHECKED -> Overall.PARTIAL
            else -> Overall.VERIFIED
        }
        return Verification(appId, version, sig, hash, size, name, overall, notes)
    }

    /** Can this manifest describe the app that is installed? A different package is importable for inspection but never verifies. */
    fun compatibility(m: ReleaseManifest, installedPackage: String): String? =
        if (m.packageId != installedPackage) "This manifest is for ${m.packageId}, not the installed $installedPackage." else null
}
