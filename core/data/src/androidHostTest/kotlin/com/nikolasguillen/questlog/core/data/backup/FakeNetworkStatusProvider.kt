package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.common.NetworkStatusProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** A [NetworkStatusProvider] whose connection is [online]: set it to simulate the connection dropping or returning. */
class FakeNetworkStatusProvider(online: Boolean = true) : NetworkStatusProvider {
    val online = MutableStateFlow(online)
    override var isUnmeteredNetworkAvailable: Boolean = true
    override val isOnline: Flow<Boolean> get() = this.online
}
