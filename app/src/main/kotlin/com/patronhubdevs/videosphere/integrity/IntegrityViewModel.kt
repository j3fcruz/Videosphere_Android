package com.patronhubdevs.videosphere.integrity

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.videosphere.core.integrity.InstalledVerifier
import com.patronhubdevs.videosphere.core.integrity.ManifestParse
import com.patronhubdevs.videosphere.core.integrity.ManifestValidator
import com.patronhubdevs.videosphere.core.integrity.ReleaseManifest
import com.patronhubdevs.videosphere.core.integrity.Verification
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** A manifest the user picked but has not yet accepted. Nothing is stored until [IntegrityViewModel.confirmImport]. */
data class PendingImport(val manifest: ReleaseManifest, val raw: ByteArray, val fileName: String?, val incompatible: String?)

data class IntegrityUi(
    val stored: StoredManifest = StoredManifest.None,
    val installedCerts: List<String>? = null,
    val pending: PendingImport? = null,
    /** Set when the last picked file was rejected; the previous manifest is untouched. */
    val rejection: List<String>? = null,
    val verification: Verification? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class IntegrityViewModel @Inject constructor(app: Application) : AndroidViewModel(app) {
    private val store = ManifestStore(app)
    private val inspector = InstalledAppInspector(app)
    private val _ui = MutableStateFlow(IntegrityUi())
    val ui: StateFlow<IntegrityUi> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        val s = withContext(Dispatchers.IO) { store.load() }
        val c = withContext(Dispatchers.IO) { inspector.signingCertSha256() }
        _ui.update { it.copy(stored = s, installedCerts = c) }
    }

    fun clearMessage() = _ui.update { it.copy(message = null) }

    /** Called with the document the user chose in the system picker. Reads at most 64 KiB and validates before anything is saved. */
    fun onPicked(uri: Uri) = viewModelScope.launch {
        _ui.update { it.copy(busy = true, rejection = null, message = null) }
        val read = withContext(Dispatchers.IO) {
            try {
                val cr = getApplication<Application>().contentResolver
                val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                val bytes = cr.openInputStream(uri)?.use { readBounded(it, ManifestValidator.MAX_BYTES + 1) }
                name to bytes
            } catch (e: Exception) { null to null }
        }
        val (name, bytes) = read
        if (bytes == null) { _ui.update { it.copy(busy = false, rejection = listOf("The file could not be read.")) }; return@launch }
        when (val p = ManifestValidator.parse(bytes)) {
            is ManifestParse.Invalid -> _ui.update { it.copy(busy = false, rejection = p.problems) }
            is ManifestParse.Valid -> {
                val incompat = InstalledVerifier.compatibility(p.manifest, getApplication<Application>().packageName)
                _ui.update { it.copy(busy = false, pending = PendingImport(p.manifest, bytes, name?.take(100), incompat)) }
            }
        }
    }

    fun cancelImport() = _ui.update { it.copy(pending = null) }

    fun confirmImport() = viewModelScope.launch {
        val p = _ui.value.pending ?: return@launch
        val ok = withContext(Dispatchers.IO) { store.save(p.raw, p.fileName, System.currentTimeMillis()) }
        val s = withContext(Dispatchers.IO) { store.load() }
        _ui.update {
            it.copy(pending = null, stored = s, verification = null,
                message = if (ok) "Manifest imported. Importing does not prove who issued it." else "Import failed. Your previous manifest was kept.")
        }
    }

    fun remove() = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.remove() }
        _ui.update { it.copy(stored = StoredManifest.None, verification = null, rejection = null, message = "Imported manifest removed. Your original file was not deleted.") }
    }

    fun verify() = viewModelScope.launch {
        val s = _ui.value.stored as? StoredManifest.Present ?: return@launch
        _ui.update { it.copy(busy = true, message = null) }
        val installed = withContext(Dispatchers.IO) { inspector.inspect() }
        _ui.update { it.copy(busy = false, verification = InstalledVerifier.verify(s.manifest, installed)) }
    }

    /** Reads at most [limit] bytes (InputStream.readNBytes needs API 33, minSdk is 26). */
    private fun readBounded(s: java.io.InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var left = limit
        while (left > 0) { val n = s.read(buf, 0, minOf(buf.size, left)); if (n < 0) break; out.write(buf, 0, n); left -= n }
        return out.toByteArray()
    }
}
