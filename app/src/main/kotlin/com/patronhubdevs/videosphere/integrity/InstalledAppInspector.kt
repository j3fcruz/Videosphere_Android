package com.patronhubdevs.videosphere.integrity

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.patronhubdevs.videosphere.core.integrity.InstalledApp
import java.io.File
import java.security.MessageDigest

/** Reads the facts the verifier compares against: all values come from the running device, none from source code. */
class InstalledAppInspector(private val context: Context) {

    /** SHA-256 of every current signing certificate (lowercase hex), or null if unreadable. */
    fun signingCertSha256(): List<String>? = try {
        val pm = context.packageManager
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            @Suppress("WrongConstant")
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
            info?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        sigs?.map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }?.takeIf { it.isNotEmpty() }
    } catch (_: Exception) { null }

    /** Blocking (hashes the installed base APK): call from a background dispatcher. */
    fun inspect(): InstalledApp {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val pkg = pm.getPackageInfo(context.packageName, 0)
        val app = context.applicationInfo
        val versionCode = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else @Suppress("DEPRECATION") pkg.versionCode.toLong()
        var hash: String? = null; var size: Long? = null; var err: String? = null
        try {
            val f = File(app.sourceDir); size = f.length()
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { s -> val buf = ByteArray(64 * 1024); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
            hash = hex(md.digest())
        } catch (e: Exception) { err = e.javaClass.simpleName }
        return InstalledApp(
            packageId = context.packageName, appLabel = pm.getApplicationLabel(app).toString(), versionName = pkg.versionName, versionCode = versionCode,
            signingCertSha256 = signingCertSha256(), baseApkSha256 = hash, baseApkSizeBytes = size,
            hasSplitApks = !app.splitSourceDirs.isNullOrEmpty(), hashError = err,
        )
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}
