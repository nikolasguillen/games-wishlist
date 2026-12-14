package com.nikolasguillen.questlog.core.domain.usecase.backup

import com.nikolasguillen.questlog.core.domain.backup.AutoBackupController
import com.nikolasguillen.questlog.core.model.AutoBackupState
import kotlinx.coroutines.flow.Flow

/** The automatic backup's availability, switch, consent, status and last backup, as the account screen shows them. */
class ObserveAutoBackupStateUseCase(
    private val controller: AutoBackupController
) {
    operator fun invoke(): Flow<AutoBackupState> = controller.state
}
