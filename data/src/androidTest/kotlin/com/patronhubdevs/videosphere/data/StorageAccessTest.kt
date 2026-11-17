package com.patronhubdevs.videosphere.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.patronhubdevs.videosphere.data.scan.AndroidStoragePermission
import com.patronhubdevs.videosphere.data.scan.MediaStoreScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Permission + MediaStore access on a real device. Requires the READ permission appropriate to the API level. */
@RunWith(AndroidJUnit4::class)
class StorageAccessTest {
    @get:Rule
    val grant: GrantPermissionRule = GrantPermissionRule.grant(
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE,
    )

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun requestedPermissionMatchesApiLevelAndNeverAllFilesAccess() {
        val perm = AndroidStoragePermission(ctx)
        val required = perm.requiredPermissions().toSet()
        when {
            Build.VERSION.SDK_INT >= 34 -> assertEquals(setOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED), required)
            Build.VERSION.SDK_INT >= 33 -> assertEquals(setOf(Manifest.permission.READ_MEDIA_VIDEO), required)
            else -> assertEquals(setOf(Manifest.permission.READ_EXTERNAL_STORAGE), required)
        }
        assertTrue(required.none { it.contains("MANAGE_EXTERNAL_STORAGE") })
        assertTrue(perm.hasVideoAccess())
    }

    @Test fun mediaStoreScanFindsAVideoInsertedByTheTest() {
        val name = "vs_test_${System.nanoTime()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/VideoSphereTest")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)!!
        try {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(ByteArray(2048)) }
            val found = MediaStoreScanner(ctx.contentResolver).scan().firstOrNull { it.displayName == name }
            assertTrue("scanner should see the inserted video", found != null)
            assertEquals(uri.toString(), found!!.uri)
            assertEquals(2048L, found.sizeBytes)
        } finally {
            ctx.contentResolver.delete(uri, null, null)
        }
    }
}
