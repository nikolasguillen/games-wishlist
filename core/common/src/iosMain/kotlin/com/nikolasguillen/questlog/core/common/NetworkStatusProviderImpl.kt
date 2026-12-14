package com.nikolasguillen.questlog.core.common

import kotlin.concurrent.AtomicInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_constrained
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.darwin.dispatch_get_main_queue

/**
 * The last network path the system reported. A path is "unmetered" when it is reachable and neither a cellular
 * "expensive" one nor in Low Data Mode, which is the closest iOS has to Android's `NET_CAPABILITY_NOT_METERED`.
 *
 * Until the monitor delivers its first path the answer is `false`: the one caller treats that as "do not start a
 * large download", the safe side. [isOnline] is `false` until then too, so the first path reads as the connection
 * coming back, which only retries an automatic backup that was waiting for it.
 */
internal class NetworkStatusProviderImpl : NetworkStatusProvider {

    private val unmetered = AtomicInt(0)

    // A StateFlow already never repeats a value, so it needs no distinctUntilChanged.
    private val online = MutableStateFlow(false)

    init {
        val monitor = nw_path_monitor_create()
        nw_path_monitor_set_update_handler(monitor) { path ->
            val usable = nw_path_get_status(path) == nw_path_status_satisfied &&
                !nw_path_is_expensive(path) &&
                !nw_path_is_constrained(path)
            unmetered.value = if (usable) 1 else 0
            online.value = nw_path_get_status(path) == nw_path_status_satisfied
        }
        nw_path_monitor_set_queue(monitor, dispatch_get_main_queue())
        nw_path_monitor_start(monitor)
    }

    override val isUnmeteredNetworkAvailable: Boolean
        get() = unmetered.value == 1

    override val isOnline: Flow<Boolean> = online.asStateFlow()
}
