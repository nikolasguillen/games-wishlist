package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.domain.settings.AutoBackupPreferenceStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** An in-memory [AutoBackupPreferenceStore] with the real store's rule: turning it on records the consent. */
class FakeAutoBackupPreferenceStore(
    enabled: Boolean = false,
    consentAccepted: Boolean = enabled
) : AutoBackupPreferenceStore {
    val enabled = MutableStateFlow(enabled)
    val consentAccepted = MutableStateFlow(consentAccepted)

    override fun observeAutoBackupEnabled(): Flow<Boolean> = enabled
    override fun observeConsentAccepted(): Flow<Boolean> = consentAccepted

    override suspend fun setAutoBackupEnabled(enabled: Boolean) {
        this.enabled.value = enabled
        if (enabled) consentAccepted.value = true
    }
}
