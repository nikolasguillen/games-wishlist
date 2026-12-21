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

    // Every outcome that already says what went wrong: a cancel stays quiet and "no account" stays "no account".
    private val classifiedFailures = listOf(
        CloudException.SignInCancelled("The Google sign-in was closed"),
        CloudException.NoAccount("No Google account is available"),
        CloudException.Timeout("A call took too long"),
        CloudException.Unauthenticated("Nobody is signed in"),
        CloudException.RecentLoginRequired("Re-authenticate first"),
        CloudException.CredentialCollision("Auth collision"),
        CloudException.CredentialAlreadyLinked("Credential already linked")
    )

    @Test
    fun `a classified failure while offline comes back as the same instance`() {
        classifiedFailures.forEach { failure ->
            assertSame(
                "${failure::class.simpleName} must not become a connectivity failure",
                failure,
                failure.reclassifyWhenOffline(isOnline = false)
            )
        }
    }

    @Test
    fun `a classified failure while online comes back as the same instance`() {
        classifiedFailures.forEach { failure ->
            assertSame(failure::class.simpleName, failure, failure.reclassifyWhenOffline(isOnline = true))
        }
    }

    @Test
    fun `an unknown failure while online stays an unexpected error`() {
        val original = CloudException.Unknown("Credential Manager failed: android.credentials.TYPE_UNKNOWN")

        assertSame(original, original.reclassifyWhenOffline(isOnline = true))
    }

    @Test
    fun `an unclassified exception while online comes back as the same instance`() {
        val original = IllegalStateException("not ours")

        assertSame(original, original.reclassifyWhenOffline(isOnline = true))
    }
}
