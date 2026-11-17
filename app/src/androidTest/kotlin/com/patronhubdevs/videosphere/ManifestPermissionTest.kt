package com.patronhubdevs.videosphere

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Guards the privacy promise on the *merged* manifest of the installed APK (including every dependency). */
@RunWith(AndroidJUnit4::class)
class ManifestPermissionTest {
    private val allowed = setOf(
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.FOREGROUND_SERVICE",
        "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
        "android.permission.POST_NOTIFICATIONS",
        // Added by AndroidX at merge time for its own non-exported receivers; not a capability grant.
        "com.patronhubdevs.videosphere.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        "com.patronhubdevs.videosphere.debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    )

    private val requested: Set<String> get() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        return info.requestedPermissions.orEmpty().toSet()
    }

    @Test fun noPermissionOutsideTheAllowList() {
        val extra = requested - allowed
        assertTrue("Unexpected permissions in merged manifest: $extra", extra.isEmpty())
    }

    @Test fun noNetworkAccessWhatsoever() {
        for (p in listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.ACCESS_WIFI_STATE")) {
            assertFalse("$p must not be requested", p in requested)
        }
    }

    @Test fun noAllFilesAccessOrLocationOrCamera() {
        for (p in requested) {
            assertFalse(p, p.contains("MANAGE_EXTERNAL_STORAGE") || p.contains("LOCATION") || p.contains("CAMERA") || p.contains("RECORD_AUDIO"))
        }
    }

    @Test fun backupIsDisabled() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val flags = ctx.packageManager.getApplicationInfo(ctx.packageName, 0).flags
        assertEquals(0, flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
    }
}
