package com.nikolasguillen.questlog.core.cloud.error

import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ConnectivityFallbackTest {

    @Test
    fun `an unknown failure while offline is a connectivity failure`() {
        val original = CloudException.Unknown("Credential Manager failed: android.credentials.TYPE_UNKNOWN")

        val result = original.reclassifyWhenOffline(isOnline = false)

        assertTrue(result is CloudException.Connectivity)
        assertSame(original, result.cause)
    }

    @Test
    fun `an unclassified exception while offline is a connectivity failure`() {
        val original = IllegalStateException("not ours")

        val result = original.reclassifyWhenOffline(isOnline = false)

        assertTrue(result is CloudException.Connectivity)
        assertSame(original, result.cause)
    }

    @Test
    fun `an io exception while offline is a connectivity failure`() {
        val original = IOException("socket closed")

        val result = original.reclassifyWhenOffline(isOnline = false)

        assertTrue(result is CloudException.Connectivity)
        assertSame(original, result.cause)
    }

    @Test
    fun `a connectivity failure while offline comes back as the same instance`() {
        val original = CloudException.Connectivity("Auth network failure: ERROR_NETWORK_REQUEST_FAILED")

        assertSame(original, original.reclassifyWhenOffline(isOnline = false))
    }
}
