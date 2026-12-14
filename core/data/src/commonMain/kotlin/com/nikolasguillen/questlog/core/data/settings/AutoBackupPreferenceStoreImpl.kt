package com.nikolasguillen.questlog.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.nikolasguillen.questlog.core.domain.settings.AutoBackupPreferenceStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val AUTO_BACKUP_ENABLED_KEY = booleanPreferencesKey("auto_backup_enabled")
private val AUTO_BACKUP_CONSENT_ACCEPTED_KEY = booleanPreferencesKey("auto_backup_consent_accepted")

/**
 * The switch and its one-time consent are the user's choices, so they live in the settings DataStore rather than in
 * Room, next to the other preferences: a recreated database must not turn automatic backup off or ask again. Both are
 * device-wide; signing out or switching accounts leaves them as they are.
 */
internal class AutoBackupPreferenceStoreImpl(
    private val settingsDataStore: DataStore<Preferences>
) : AutoBackupPreferenceStore {

    override fun observeAutoBackupEnabled(): Flow<Boolean> =
        settingsDataStore.data.map { prefs -> prefs[AUTO_BACKUP_ENABLED_KEY] ?: false }

    override fun observeConsentAccepted(): Flow<Boolean> =
        settingsDataStore.data.map { prefs -> prefs[AUTO_BACKUP_CONSENT_ACCEPTED_KEY] ?: false }

    // One edit, so the switch can never be on without the consent recorded.
    override suspend fun setAutoBackupEnabled(enabled: Boolean) {
        settingsDataStore.edit { prefs ->
            prefs[AUTO_BACKUP_ENABLED_KEY] = enabled
            if (enabled) prefs[AUTO_BACKUP_CONSENT_ACCEPTED_KEY] = true
        }
    }
}
