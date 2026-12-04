package com.hcwebhook.app

import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebhookManagerRetryTest {
    @Test
    fun transientHandshakeFailureIsRetryable() {
        assertTrue(WebhookManager.isRetryableException(SSLHandshakeException("Connection closed by peer")))
    }

    @Test
    fun certificateFailureIsNotRetryable() {
        val e = SSLHandshakeException("validation failed").apply { initCause(CertificateException("bad")) }
        assertFalse(WebhookManager.isRetryableException(e))
        assertFalse(WebhookManager.isRetryableException(SSLPeerUnverifiedException("no peer")))
    }
}
