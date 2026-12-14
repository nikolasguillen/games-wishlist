package com.nikolasguillen.questlog.core.common

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.NetworkInterface
import java.net.SocketException
import kotlin.time.Duration.Companion.seconds

/**
 * A desktop has no metered-connection signal the app can read, and the one caller only uses the answer to hold back a
 * large on-device model download, which desktop does not offer. So the connection is always treated as unmetered.
 *
 * The JVM has no connectivity callback either, so [isOnline] polls every [ONLINE_POLL_INTERVAL] for an interface that
 * is up, not the loopback, and has an address. A backup waiting for the connection therefore starts at most one poll
 * plus the quiet window after it returns, well inside the 30 seconds SC-003 allows.
 */
internal class NetworkStatusProviderImpl : NetworkStatusProvider {

    override val isUnmeteredNetworkAvailable: Boolean = true

    override val isOnline: Flow<Boolean> = flow {
        while (true) {
            emit(hasUsableInterface())
            delay(ONLINE_POLL_INTERVAL)
        }
    }.flowOn(Dispatchers.IO).distinctUntilChanged()

    private fun hasUsableInterface(): Boolean = try {
        NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().any { networkInterface ->
            networkInterface.isUp && !networkInterface.isLoopback && networkInterface.inetAddresses.hasMoreElements()
        }
    } catch (_: SocketException) {
        false
    }

    private companion object {
        val ONLINE_POLL_INTERVAL = 15.seconds
    }
}
