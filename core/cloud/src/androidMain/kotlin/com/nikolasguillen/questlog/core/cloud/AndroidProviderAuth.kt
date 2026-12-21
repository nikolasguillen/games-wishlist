package com.nikolasguillen.questlog.core.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.nikolasguillen.questlog.core.cloud.error.CloudException
import com.nikolasguillen.questlog.core.cloud.error.reclassifyWhenOffline
import com.nikolasguillen.questlog.core.cloud.error.toCloudException
import com.nikolasguillen.questlog.core.cloud.model.CloudProvider
import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.AuthCredential
import dev.gitlive.firebase.auth.GoogleAuthProvider
import dev.gitlive.firebase.auth.auth
import kotlin.coroutines.cancellation.CancellationException

/**
 * Google through Credential Manager: the ID token it returns goes to GitLive. Google is the only method Android
 * offers, so Apple's web flow is not here.
 */
internal class AndroidProviderAuth(
    private val context: Context,
    private val activityTracker: CurrentActivityTracker,
    private val webClientId: String
) : PlatformProviderAuth {

    override val provider = CloudProvider.GOOGLE

    private val auth get() = Firebase.auth

    override suspend fun signIn(onAccountPicked: () -> Unit) = withOfflineFallback {
        val credential = googleCredential()
        onAccountPicked()
        auth.signInWithCredential(credential)
        Unit
    }

    override suspend fun reauthenticate(onAccountPicked: () -> Unit): AppleGrant? = withOfflineFallback {
        val user = auth.currentUser ?: throw CloudException.Unauthenticated("Nobody is signed in")
        val credential = googleCredential()
        onAccountPicked()
        user.reauthenticate(credential)
        null
    }

    // Google keeps no server-side grant for this app to revoke, and reauthenticate never returns one here.
    override suspend fun revokeApple(grant: AppleGrant) = Unit

    override suspend fun clearProviderState() {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }

    private suspend fun googleCredential(): AuthCredential {
        // With no resumed Activity the user left the app mid-tap, which is a cancelled sign-in.
        val activity = activityTracker.current
            ?: throw CloudException.SignInCancelled("The app is not in the foreground")
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()
        val credential = try {
            CredentialManager.create(activity).getCredential(activity, request).credential
        } catch (e: GetCredentialCancellationException) {
            throw CloudException.SignInCancelled("The Google sign-in was closed", e)
        } catch (e: NoCredentialException) {
            // Not a cancel: the user never saw a sheet, so the screen has to say why nothing happened.
            throw CloudException.NoAccount("No Google account is available", e)
        } catch (e: GetCredentialException) {
            // Credential Manager's other failures (provider misconfigured, interrupted, unknown) are not ours to
            // classify; wrapping them keeps this module's contract and the cause for the log.
            throw CloudException.Unknown("Credential Manager failed: ${e.type}", e)
        }
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw CloudException.Unknown("Credential Manager returned an unexpected credential type")
        }
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        return GoogleAuthProvider.credential(idToken, null)
    }

    /**
     * Runs a whole sign-in step and, when it fails offline for a reason nothing classified, reports it as no connection.
     *
     * Both steps are covered, Credential Manager and then Firebase, because no log recorded which of them failed when
     * the network dropped. The connection is read when the failure arrives, not when the sign-in starts.
     */
    private suspend fun <T> withOfflineFallback(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw e.toCloudException().reclassifyWhenOffline(isOnline())
    }

    /**
     * Whether the device can reach the internet right now: an active network with both `INTERNET` and `VALIDATED`, the
     * same test as `NetworkStatusProviderImpl.canReachInternet()` in `:core:common`. It is repeated here on purpose, to
     * keep `:core:cloud` from depending on `:core:common` for five lines. A captive portal has `INTERNET` without
     * `VALIDATED`, and a sign-in that fails there did fail for lack of a connection.
     */
    private fun isOnline(): Boolean {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
