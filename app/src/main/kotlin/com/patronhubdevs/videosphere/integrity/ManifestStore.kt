package com.patronhubdevs.videosphere.integrity

import android.content.Context
import com.patronhubdevs.videosphere.core.integrity.ManifestParse
import com.patronhubdevs.videosphere.core.integrity.ManifestValidator
import com.patronhubdevs.videosphere.core.integrity.ReleaseManifest
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

sealed interface StoredManifest {
    data object None : StoredManifest
    data class Present(val manifest: ReleaseManifest, val raw: String, val fileName: String?, val importedAtMs: Long?) : StoredManifest
    data class Corrupted(val reason: String) : StoredManifest
}

/**
 * The imported release manifest lives only in private app storage (never a trusted copy elsewhere). The original bytes are kept
 * verbatim; every load re-validates them. A replacement is validated first and swapped in atomically, so a failed import can never
 * damage the previously imported manifest.
 */
class ManifestStore(context: Context) {
    private val dir = File(context.filesDir, "integrity")
    private val manifestFile = File(dir, "manifest.json")
    private val metaFile = File(dir, "meta.properties")

    @Synchronized fun load(): StoredManifest {
        if (!manifestFile.exists()) return StoredManifest.None
        return try {
            val raw = manifestFile.readBytes()
            when (val p = ManifestValidator.parse(raw)) {
                is ManifestParse.Invalid -> StoredManifest.Corrupted("The stored manifest no longer validates (${p.problems.first()}).")
                is ManifestParse.Valid -> {
                    val meta = readMeta()
                    // Metadata only counts if it describes exactly these bytes.
                    val fresh = meta?.getProperty("sha256") == sha256(raw)
                    StoredManifest.Present(p.manifest, raw.toString(Charsets.UTF_8), if (fresh) meta?.getProperty("name") else null, if (fresh) meta?.getProperty("at")?.toLongOrNull() else null)
                }
            }
        } catch (e: Exception) { StoredManifest.Corrupted("The stored manifest could not be read.") }
    }

    /** Re-validates [raw]; returns false (and changes nothing) unless it is a valid schema v1 manifest. */
    @Synchronized fun save(raw: ByteArray, displayName: String?, nowMs: Long): Boolean {
        if (ManifestValidator.parse(raw) !is ManifestParse.Valid) return false
        return try {
            dir.mkdirs()
            val tmp = File(dir, "manifest.json.tmp"); tmp.writeBytes(raw)
            Files.move(tmp.toPath(), manifestFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            val props = Properties().apply {
                setProperty("sha256", sha256(raw)); setProperty("at", nowMs.toString()); setProperty("schema", "1")
                displayName?.let { setProperty("name", it.take(100)) }
            }
            val mtmp = File(dir, "meta.properties.tmp"); mtmp.outputStream().use { props.store(it, null) }
            Files.move(mtmp.toPath(), metaFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (_: Exception) { File(dir, "manifest.json.tmp").delete(); File(dir, "meta.properties.tmp").delete(); false }
    }

    /** Deletes only the app's private copy; the user's original file is never touched. */
    @Synchronized fun remove() { manifestFile.delete(); metaFile.delete() }

    private fun readMeta(): Properties? = try { Properties().also { p -> metaFile.inputStream().use { p.load(it) } } } catch (_: Exception) { null }
    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
