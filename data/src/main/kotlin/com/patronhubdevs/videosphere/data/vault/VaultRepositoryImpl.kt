package com.patronhubdevs.videosphere.data.vault

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import com.patronhubdevs.videosphere.core.model.VaultItem
import com.patronhubdevs.videosphere.core.repository.VaultRepository
import com.patronhubdevs.videosphere.core.repository.VaultResult
import com.patronhubdevs.videosphere.core.vault.DecryptingReader
import com.patronhubdevs.videosphere.core.vault.ProxyReadStats
import com.patronhubdevs.videosphere.core.vault.SeekableSource
import com.patronhubdevs.videosphere.core.vault.VaultReconciler
import com.patronhubdevs.videosphere.core.vault.VaultCrypto
import com.patronhubdevs.videosphere.data.db.UserDao
import com.patronhubdevs.videosphere.data.db.VaultItemEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

class VaultRepositoryImpl(
    private val context: Context,
    private val dao: UserDao,
    private val keys: VaultKeyManager,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : VaultRepository {
    private val dir = File(context.filesDir, "vault")
    private val inFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val reconcileLock = Mutex()

    /** Receives count/offset-only diagnostics lines for proxy-fd playback (set by the app in debug builds). */
    @Volatile var diagnosticsSink: ((String) -> Unit)? = null
    /** Called after destroyEverything() so PIN/biometric settings do not outlive the key material. */
    @Volatile var onDestroyed: (() -> Unit)? = null

    /** Stats of the most recent vault playback session, for on-device diagnosis (see DEVICE_TEST_VAULT.md). */
    @Volatile var lastProxyStats: ProxyReadStats? = null; private set
    private val _unlocked = MutableStateFlow(keys.isUnlocked)

    override val isInitialized: Boolean get() = keys.exists
    override val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    override fun observeItems(): Flow<List<VaultItem>> =
        combine(dao.observeVault(), _unlocked) { rows, open ->
            if (!open) emptyList()
            else rows.map { VaultItem(it.id, keys.decryptString(it.nameEnc), it.sizeBytes, it.addedAt) }
        }

    override suspend fun setUp(passphrase: CharArray): VaultResult = withContext(Dispatchers.Default) {
        require(passphrase.size >= MIN_PASSPHRASE) { "Passphrase must be at least $MIN_PASSPHRASE characters" }
        map(keys.setUp(passphrase)).also { if (it == VaultResult.Ok) runCatching { reconcile() } }
    }

    override suspend fun unlock(passphrase: CharArray): VaultResult = withContext(Dispatchers.Default) {
        map(keys.unlock(passphrase)).also { if (it == VaultResult.Ok) runCatching { reconcile() } }
    }

    private fun map(o: VaultKeyManager.Outcome): VaultResult {
        _unlocked.value = keys.isUnlocked
        return when (o) {
            VaultKeyManager.Outcome.Ok -> VaultResult.Ok
            VaultKeyManager.Outcome.WrongPassphrase -> VaultResult.WrongPassphrase
            is VaultKeyManager.Outcome.Error -> VaultResult.Failed(o.message)
        }
    }

    /** Call after PIN or biometric unlock put the key into [VaultKeyManager]: publishes the state and reconciles. */
    suspend fun onKeyUnlockedExternally() = withContext(Dispatchers.Default) {
        _unlocked.value = keys.isUnlocked
        if (keys.isUnlocked) runCatching { reconcile() }
    }

    /** Changes the Master Password. Existing vault files are untouched; PIN/biometric stay valid. */
    suspend fun changeMasterPassword(old: CharArray, new: CharArray): VaultResult = withContext(Dispatchers.Default) {
        if (new.size < MIN_PASSPHRASE) return@withContext VaultResult.Failed("Master Password must be at least $MIN_PASSPHRASE characters")
        when (val o = keys.changePassphrase(old, new)) {
            VaultKeyManager.Outcome.Ok -> VaultResult.Ok
            VaultKeyManager.Outcome.WrongPassphrase -> VaultResult.WrongPassphrase
            is VaultKeyManager.Outcome.Error -> VaultResult.Failed(o.message)
        }
    }

    override fun lock() {
        keys.lock()
        _unlocked.value = false
    }

    override suspend fun importVideo(sourceUri: String, displayName: String): VaultResult = withContext(io) {
        if (!keys.isUnlocked) return@withContext VaultResult.Failed("Vault is locked")
        dir.mkdirs()
        val id = UUID.randomUUID().toString()
        val tmp = File(dir, "$id${VaultReconciler.TEMP_SUFFIX}")
        // Marked in-flight until the DB row exists, so a concurrent reconcile() never treats the half-finished
        // import as an orphan or a stale temp.
        inFlight += id
        try {
            val uri = Uri.parse(sourceUri)
            val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            if (size < 0) return@withContext VaultResult.Failed("Cannot determine file size; import aborted")
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext VaultResult.Failed("Cannot open source file")
            input.use { ins ->
                tmp.outputStream().buffered().use { out ->
                    VaultCrypto.encrypt(BufferedInputStream(ins), out, keys.requireKey(), size)
                }
            }
            val finalFile = File(dir, "$id.vsv")
            if (!tmp.renameTo(finalFile)) return@withContext VaultResult.Failed("Could not finalise vault file")
            dao.insertVaultItem(VaultItemEntity(id, keys.encryptString(displayName), size, now()))
            VaultResult.Ok
        } catch (e: Exception) {
            VaultResult.Failed(e.message ?: "Import failed")
        } finally {
            tmp.delete()
            inFlight -= id
        }
    }

    override suspend fun reconcile(): VaultReconciler.Report = withContext(io) {
        if (!keys.isUnlocked) return@withContext VaultReconciler.Report()
        reconcileLock.withLock {
            dir.mkdirs()
            val names = dir.list().orEmpty().toList()
            val plan = VaultReconciler.plan(
                fileNames = names,
                rowIds = dao.vaultIds().toSet(),
                inFlightIds = inFlight.toSet(),
                nowMs = now(),
                lastModified = { File(dir, it).lastModified() },
            )
            if (plan.isEmpty) return@withLock VaultReconciler.Report()
            var adopted = 0
            var unverified = 0
            val key = keys.requireKey()
            for (id in plan.orphanCandidates) {
                val f = File(dir, "$id${VaultReconciler.FINAL_SUFFIX}")
                val plainSize = try {
                    RandomAccessFile(f, "r").use { raf ->
                        VaultReconciler.verify(object : SeekableSource {
                            override val size: Long = raf.length()
                            override fun readAt(position: Long, dst: ByteArray, off: Int, len: Int): Int {
                                raf.seek(position); return raf.read(dst, off, len)
                            }
                        }, key)
                    }
                } catch (_: Exception) { null }
                if (plainSize == null) {
                    unverified++ // left on disk, untouched
                } else {
                    // The original display name was stored only in the lost row; use a neutral placeholder.
                    dao.insertVaultItem(
                        VaultItemEntity(id, keys.encryptString("Recovered ${id.take(8)}"), plainSize, f.lastModified()),
                    )
                    adopted++
                }
            }
            var removedRows = 0
            for (id in plan.danglingRowIds) { dao.deleteVaultItem(id); removedRows++ }
            var removedTemps = 0
            for (name in plan.staleTempFiles) if (File(dir, name).delete()) removedTemps++
            VaultReconciler.Report(adopted, removedRows, removedTemps, unverified)
        }
    }

    override suspend fun delete(id: String) = withContext(io) {
        File(dir, "$id.vsv").delete()
        dao.deleteVaultItem(id)
        Unit
    }

    override suspend fun destroyEverything() = withContext(io) {
        lock()
        dir.listFiles()?.forEach { it.delete() }
        dao.clearVault()
        keys.destroy()
        onDestroyed?.invoke()
        Unit
    }

    /**
     * Opens a vault item as a seekable *plaintext* file descriptor that decrypts on demand, so decrypted video is
     * never written to disk. Needs API 26+ (ProxyFileDescriptorCallback). UNVERIFIED on device: depends on LibVLC
     * accepting a proxy descriptor; see TESTING.md "Vault playback".
     */
    fun openPlaintextDescriptor(id: String): Pair<ParcelFileDescriptor, () -> Unit> {
        val key = keys.requireKey()
        val raf = RandomAccessFile(File(dir, "$id.vsv"), "r")
        val source = object : SeekableSource {
            override val size: Long = raf.length()
            override fun readAt(position: Long, dst: ByteArray, off: Int, len: Int): Int {
                raf.seek(position)
                return raf.read(dst, off, len)
            }
        }
        val reader = DecryptingReader(source, key)
        val stats = ProxyReadStats().also { it.onOpen(reader.plainSize) }
        lastProxyStats = stats
        val thread = HandlerThread("vault-proxy").apply { start() }
        val cleanup = {
            runCatching { raf.close() }
            thread.quitSafely()
            Unit
        }
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = reader.plainSize
            override fun onRead(offset: Long, size: Int, data: ByteArray): Int = try {
                reader.readAt(offset, data, 0, size).coerceAtLeast(0).also { stats.onRead(offset, size, it) }
            } catch (e: Exception) {
                // Never include content or keys; the exception class and offset are enough to diagnose.
                stats.onError("${e.javaClass.simpleName} at offset $offset")
                throw ErrnoException("vault read", OsConstants.EIO)
            }
            override fun onRelease() {
                stats.onRelease()
                diagnosticsSink?.invoke("VaultProxy ${stats.snapshot().summary()}")
                cleanup()
            }
        }
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val pfd = sm.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper))
        return pfd to { runCatching { pfd.close() }; Unit }
    }

    companion object {
        const val MIN_PASSPHRASE = 8
    }
}
