package com.patronhubdevs.videosphere.data.scan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Seam so permission-dependent behaviour (library refresh, UI states) is testable without a device. */
interface StoragePermission {
    /** True if MediaStore video queries can return anything at all (full or partial access). */
    fun hasVideoAccess(): Boolean

    /** True on Android 14+ when the user granted only a hand-picked subset of videos. */
    fun isPartialAccess(): Boolean

    /** Runtime permission names the UI should request for this API level. */
    fun requiredPermissions(): Array<String>
}

class AndroidStoragePermission(private val context: Context) : StoragePermission {
    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    override fun hasVideoAccess(): Boolean = when {
        Build.VERSION.SDK_INT >= 34 ->
            granted(Manifest.permission.READ_MEDIA_VIDEO) || granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> granted(Manifest.permission.READ_MEDIA_VIDEO)
        else -> granted(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    override fun isPartialAccess(): Boolean =
        Build.VERSION.SDK_INT >= 34 &&
            !granted(Manifest.permission.READ_MEDIA_VIDEO) &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

    override fun requiredPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 ->
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}
