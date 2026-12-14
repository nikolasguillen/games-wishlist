package com.nikolasguillen.questlog.core.domain.usecase.backup

import com.nikolasguillen.questlog.core.domain.settings.AutoBackupPreferenceStore

/** Turns automatic backup on or off. Turning it on also records the one-time consent. */
class SetAutoBackupEnabledUseCase(
    private val store: AutoBackupPreferenceStore
) {
    suspend operator fun invoke(enabled: Boolean) = store.setAutoBackupEnabled(enabled)
}
