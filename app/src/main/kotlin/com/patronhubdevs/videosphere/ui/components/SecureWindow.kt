package com.patronhubdevs.videosphere.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

object SecureWindow {
    fun apply(window: Window, secure: Boolean) {
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun isSecure(window: Window): Boolean = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
}

/**
 * While this composable is in the composition its host window blocks screenshots, screen recording and the Recents
 * thumbnail; the flag is cleared on leaving, so the rest of the app is not affected. Survives configuration changes
 * because both activities handle them themselves (window is not recreated).
 */
@Composable
fun SecureScreen() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        val window = activity?.window
        if (window != null) SecureWindow.apply(window, true)
        onDispose { if (window != null) SecureWindow.apply(window, false) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
