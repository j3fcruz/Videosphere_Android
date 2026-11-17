package com.patronhubdevs.videosphere.core.security

import com.patronhubdevs.videosphere.core.model.MediaOrigin

/** Decides when the OS must be told to block screenshots / recents thumbnails (FLAG_SECURE). */
object SecureWindowPolicy {
    /** Only decrypted vault content is protected; ordinary library playback keeps screenshots enabled. */
    fun isSensitive(origin: MediaOrigin): Boolean = origin == MediaOrigin.VAULT

    /** A queue is protected if any item in it is sensitive (a mixed queue must never expose the vault item). */
    fun requiresSecureWindow(origins: Collection<MediaOrigin>): Boolean = origins.any(::isSensitive)
}
