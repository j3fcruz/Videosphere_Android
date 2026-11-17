package com.patronhubdevs.videosphere.core.vault

import javax.crypto.SecretKey

/**
 * Pure planning/verification logic for reconciling the vault directory with the database index.
 *
 * Safety rules (deliberate):
 *  - A final `<uuid>.vsv` file with no database row is an ORPHAN. It is never deleted. If it authenticates with the
 *    current key it is re-adopted under a placeholder name (the real name lived only in the lost row); otherwise it
 *    is left untouched and only counted, because it may be recoverable later (other key state, partial copy, ...).
 *  - A database row whose file is missing is DANGLING; only the row (metadata) is removed - there is nothing left to
 *    recover from it.
 *  - `<uuid>.vsv.tmp` files are partial imports; the plaintext original was never touched by an import, so a stale
 *    temp is removed. Temps of an import in this process, or younger than [TEMP_GRACE_MS], are left alone.
 *  - Files whose names do not match the vault naming scheme are never touched.
 *  - The plan for an already-consistent state is empty, so running it repeatedly is idempotent, and every step is an
 *    independent, individually safe operation, so a crash at any point just leaves work for the next run.
 */
object VaultReconciler {
    const val TEMP_GRACE_MS = 60_000L
    const val FINAL_SUFFIX = ".vsv"
    const val TEMP_SUFFIX = ".vsv.tmp"
    private val UUID = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    data class Plan(
        val orphanCandidates: List<String>,
        val danglingRowIds: List<String>,
        val staleTempFiles: List<String>,
        val ignoredFiles: List<String>,
    ) {
        val isEmpty get() = orphanCandidates.isEmpty() && danglingRowIds.isEmpty() && staleTempFiles.isEmpty()
    }

    data class Report(
        val adopted: Int = 0,
        val removedDanglingRows: Int = 0,
        val removedStaleTemps: Int = 0,
        /** Orphaned files that did not authenticate; left on disk untouched. */
        val unverifiedOrphans: Int = 0,
    ) {
        val changedAnything get() = adopted + removedDanglingRows + removedStaleTemps > 0
    }

    fun plan(
        fileNames: Collection<String>,
        rowIds: Set<String>,
        inFlightIds: Set<String>,
        nowMs: Long,
        lastModified: (String) -> Long,
    ): Plan {
        val finals = HashSet<String>()
        val orphans = ArrayList<String>()
        val temps = ArrayList<String>()
        val ignored = ArrayList<String>()
        for (name in fileNames.sorted()) {
            when {
                name.endsWith(TEMP_SUFFIX) -> {
                    val id = name.removeSuffix(TEMP_SUFFIX)
                    if (!UUID.matches(id)) ignored += name
                    else if (id !in inFlightIds && nowMs - lastModified(name) >= TEMP_GRACE_MS) temps += name
                }
                name.endsWith(FINAL_SUFFIX) -> {
                    val id = name.removeSuffix(FINAL_SUFFIX)
                    if (!UUID.matches(id)) { ignored += name; continue }
                    finals += id
                    if (id !in rowIds && id !in inFlightIds) orphans += id
                }
                else -> ignored += name
            }
        }
        val dangling = rowIds.filter { it !in finals && it !in inFlightIds }.sorted()
        return Plan(orphans, dangling, temps, ignored)
    }

    /**
     * Returns the plaintext size if [src] is a complete vault file that authenticates under [key], else null.
     * Checks header, exact file length, and AES-GCM authentication of the first and last chunk.
     */
    fun verify(src: SeekableSource, key: SecretKey): Long? = try {
        val h = VaultCrypto.readHeader(src)
        if (src.size != h.encryptedSize) {
            null
        } else {
            if (h.chunkCount > 0) {
                VaultCrypto.decryptChunk(src, key, h, 0)
                if (h.chunkCount > 1) VaultCrypto.decryptChunk(src, key, h, h.chunkCount - 1)
            }
            h.plainSize
        }
    } catch (_: Exception) {
        null
    }

    fun isVaultId(id: String) = UUID.matches(id)
}
