package com.patronhubdevs.videosphere.data.repo

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.os.Build
import com.patronhubdevs.videosphere.core.engine.MediaSource
import com.patronhubdevs.videosphere.core.format.MediaExtensions
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.core.playback.SourceResolver
import com.patronhubdevs.videosphere.core.playback.SubtitleCandidate
import com.patronhubdevs.videosphere.core.playback.SubtitleFinder
import com.patronhubdevs.videosphere.core.playback.SubtitleMatcher
import com.patronhubdevs.videosphere.core.security.UriPolicy
import com.patronhubdevs.videosphere.data.db.UserDao
import com.patronhubdevs.videosphere.data.scan.SafScanner
import com.patronhubdevs.videosphere.data.vault.VaultRepositoryImpl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Opens playable sources. content:// URIs go through a file descriptor; vault items through a decrypting proxy. */
class SourceResolverImpl(
    private val resolver: ContentResolver,
    private val vault: VaultRepositoryImpl,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SourceResolver {
    override suspend fun resolve(item: QueueItem): MediaSource = withContext(io) {
        if (item.origin == MediaOrigin.VAULT) {
            val (pfd, close) = vault.openPlaintextDescriptor(item.key.removePrefix(VAULT_PREFIX))
            return@withContext MediaSource.DescriptorSource(pfd.fileDescriptor, close)
        }
        val uri = Uri.parse(item.key)
        when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> {
                val pfd = resolver.openFileDescriptor(uri, "r")
                    ?: throw java.io.FileNotFoundException("Cannot open ${item.title}")
                MediaSource.DescriptorSource(pfd.fileDescriptor) { runCatching { pfd.close() } }
            }
            else -> {
                // Defence in depth: the activity already validates external URIs, but nothing that is not an allowed
                // content:// or shared-storage file:// URI may ever reach the native engine.
                val d = UriPolicy.evaluate(item.key)
                if (d is UriPolicy.Decision.Rejected) throw SecurityException("Blocked source: ${d.reason}")
                MediaSource.UriSource(item.key)
            }
        }
    }

    companion object {
        const val VAULT_PREFIX = "vault:"
    }
}

/**
 * Finds sibling subtitle files. Scoped storage hides non-media files from MediaStore, so this only works where
 * the user granted the folder via SAF (SAF videos directly; MediaStore videos when a granted tree covers them).
 * Found files are copied to the app cache so LibVLC can read a plain file:// path.
 */
class SubtitleFinderImpl(
    private val context: Context,
    private val userDao: UserDao,
    private val saf: SafScanner,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SubtitleFinder {
    private val resolver get() = context.contentResolver

    override suspend fun find(item: QueueItem): List<SubtitleCandidate> = withContext(io) {
        when (item.origin) {
            MediaOrigin.SAF -> findForSaf(Uri.parse(item.key), item.title)
            MediaOrigin.MEDIA_STORE -> findForMediaStore(Uri.parse(item.key), item.title)
            else -> emptyList()
        }
    }

    private fun findForSaf(videoUri: Uri, title: String): List<SubtitleCandidate> = try {
        val docId = DocumentsContract.getDocumentId(videoUri)
        val tree = DocumentsContract.buildTreeDocumentUri(videoUri.authority, DocumentsContract.getTreeDocumentId(videoUri))
        siblings(tree, parentOf(docId), title)
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun findForMediaStore(videoUri: Uri, title: String): List<SubtitleCandidate> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        return try {
            var relPath: String? = null
            var volume: String? = null
            resolver.query(
                videoUri,
                arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.VOLUME_NAME),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) { relPath = c.getString(0); volume = c.getString(1) } }
            val rel = relPath?.trimEnd('/') ?: return emptyList()
            val vol = if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "primary" else volume ?: return emptyList()
            val parentId = "$vol:$rel"
            for (root in userDao.safRoots()) {
                val treeUri = Uri.parse(root.treeUri)
                val treeId = DocumentsContract.getTreeDocumentId(treeUri)
                if (parentId == treeId || parentId.startsWith("$treeId/")) {
                    val found = siblings(treeUri, parentId, title)
                    if (found.isNotEmpty()) return found
                }
            }
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parentOf(docId: String): String =
        if ('/' in docId) docId.substringBeforeLast('/') else docId.substringBefore(':') + ":"

    private fun siblings(tree: Uri, parentId: String, videoName: String): List<SubtitleCandidate> {
        val entries = saf.list(tree, parentId).filter { MediaExtensions.isSubtitleFileName(it.name) }
        val byName = entries.associateBy { it.name }
        val matched = SubtitleMatcher.matches(videoName, entries.map { it.name })
        return matched.mapNotNull { name ->
            val e = byName[name] ?: return@mapNotNull null
            if (e.size > MAX_SUBTITLE_BYTES) return@mapNotNull null
            val src = DocumentsContract.buildDocumentUriUsingTree(tree, e.docId)
            copyToCache(src, name)?.let { SubtitleCandidate(Uri.fromFile(it).toString(), name) }
        }
    }

    /** Copies an arbitrary subtitle document (also used for manual "load subtitle" picks) into the cache. */
    fun copyToCache(src: Uri, name: String): File? {
        return try {
            val dir = File(context.cacheDir, "subs").apply { mkdirs() }
            val hash = MessageDigest.getInstance("SHA-1").digest(src.toString().toByteArray())
                .joinToString("") { "%02x".format(it) }.take(16)
            val out = File(dir, "$hash.${MediaExtensions.extensionOf(name).ifEmpty { "srt" }}")
            if (!out.exists()) {
                val input = resolver.openInputStream(src) ?: return null
                input.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val MAX_SUBTITLE_BYTES = 5L * 1024 * 1024
    }
}
