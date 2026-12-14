package com.nikolasguillen.questlog.core.domain.backup

import com.nikolasguillen.questlog.core.model.AutoBackupState
import kotlinx.coroutines.flow.StateFlow

/**
 * Runs the automatic backup for as long as the app process lives: it watches the user's data, waits for a quiet
 * moment and backs up when it is safe. It never shows anything to the user (no dialog, snackbar or notification);
 * the account screen only reads [state].
 */
interface AutoBackupController {
    /** Starts watching. Idempotent: called once from each platform's entry point after Koin starts. */
    fun start()

    /** The current state. Hot: replays the latest value to every new collector. */
    val state: StateFlow<AutoBackupState>
}
