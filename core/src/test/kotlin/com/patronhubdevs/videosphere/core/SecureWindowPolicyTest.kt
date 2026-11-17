package com.patronhubdevs.videosphere.core

import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.security.SecureWindowPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureWindowPolicyTest {
    @Test fun `only vault content is sensitive`() {
        assertTrue(SecureWindowPolicy.isSensitive(MediaOrigin.VAULT))
        for (o in listOf(MediaOrigin.MEDIA_STORE, MediaOrigin.SAF, MediaOrigin.EXTERNAL)) assertFalse("$o", SecureWindowPolicy.isSensitive(o))
    }

    @Test fun `ordinary queues keep screenshots enabled`() {
        assertFalse(SecureWindowPolicy.requiresSecureWindow(emptyList()))
        assertFalse(SecureWindowPolicy.requiresSecureWindow(listOf(MediaOrigin.MEDIA_STORE, MediaOrigin.SAF, MediaOrigin.EXTERNAL)))
    }

    @Test fun `any vault item protects the whole queue`() {
        assertTrue(SecureWindowPolicy.requiresSecureWindow(listOf(MediaOrigin.MEDIA_STORE, MediaOrigin.VAULT)))
        assertTrue(SecureWindowPolicy.requiresSecureWindow(listOf(MediaOrigin.VAULT)))
    }
}
