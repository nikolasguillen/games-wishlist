package com.nikolasguillen.questlog.core.common

import kotlinx.coroutines.flow.Flow

/**
 * The device's connection. Unlike [AppVersionProvider], this cannot be read once at construction — it changes while
 * the app runs — so [isUnmeteredNetworkAvailable] is computed fresh on every access and [isOnline] follows it.
 */
interface NetworkStatusProvider {

    /** `true` only on an unmetered connection (Wi-Fi or Ethernet) — never on mobile data, metered or not. */
    val isUnmeteredNetworkAvailable: Boolean

    /**
     * Whether the device can reach the internet now: the current value first, then every change, never the same value
     * twice in a row. A hint for retrying when the connection returns, not a promise that a request will succeed.
     */
    val isOnline: Flow<Boolean>
}
