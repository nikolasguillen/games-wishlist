package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.domain.backup.AutoBackupAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Availability fixed when the app is built, from the Gradle property `questlog.autoBackupAvailable` (`false` in the
 * committed `gradle.properties`). The Pro unlock system will replace this binding, not this class's callers.
 */
internal class BuildFlagAutoBackupAvailability : AutoBackupAvailability {
    override fun observeAvailable(): Flow<Boolean> = flowOf(AutoBackupBuildFlags.AVAILABLE)
}
