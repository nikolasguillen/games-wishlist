package com.nikolasguillen.questlog.feature.settings.mapper

import com.nikolasguillen.questlog.core.common.DateUtils
import com.nikolasguillen.questlog.core.model.Account
import com.nikolasguillen.questlog.core.model.AuthProvider
import com.nikolasguillen.questlog.core.model.AutoBackupPauseReason
import com.nikolasguillen.questlog.core.model.AutoBackupState
import com.nikolasguillen.questlog.core.model.AutoBackupStatus
import com.nikolasguillen.questlog.core.model.BackupInfo
import com.nikolasguillen.questlog.core.model.RepositoryError
import com.nikolasguillen.questlog.core.ui.mapper.toUiText
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.settings.model.AccountUiModel
import com.nikolasguillen.questlog.feature.settings.model.AutoBackupUiModel
import com.nikolasguillen.questlog.feature.settings.model.BackupStatusUiModel
import com.nikolasguillen.questlog.feature.settings.resources.Res
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_offline
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_paused_empty
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_paused_other_backup
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_problem
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_saving
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_sign_in_again
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_status_up_to_date
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_last_backup
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_provider_apple
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_provider_google
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_summary_games
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_summary_lists

private const val SUMMARY_SEPARATOR = ", "

internal fun Account.toUiModel() = AccountUiModel(
    email = email,
    linkedProviders = AuthProvider.entries.filter { it in providers }
)

/**
 * The backup card's content. The date is formatted here, in the device's locale and time zone, so no composable has to.
 * The counts are plurals, so "1 list, 1 game" reads correctly.
 */
internal fun BackupInfo.toUiModel() = BackupStatusUiModel.Available(
    lastBackup = UiText.StringResource(Res.string.account_backup_last_backup, DateUtils.formatDateTime(createdAt)),
    summary = UiText.CompoundString(
        texts = listOf(
            UiText.PluralResource(Res.plurals.account_backup_summary_lists, listCount, listCount),
            UiText.PluralResource(Res.plurals.account_backup_summary_games, gameCount, gameCount)
        ),
        separator = SUMMARY_SEPARATOR
    )
)

internal fun AuthProvider.toLabelUiText(): UiText = when (this) {
    AuthProvider.GOOGLE -> UiText.StringResource(Res.string.account_backup_provider_google)
    AuthProvider.APPLE -> UiText.StringResource(Res.string.account_backup_provider_apple)
}

/**
 * The automatic backup section, or `null` when automatic backup does not exist in this build. A pause and a failure
 * are problems: they mean the cloud copy is no longer following the device.
 */
internal fun AutoBackupState.toUiModel(): AutoBackupUiModel? = if (!available) {
    null
} else {
    AutoBackupUiModel(
        enabled = enabled,
        status = status.toUiText(),
        isProblem = status is AutoBackupStatus.Paused || status is AutoBackupStatus.Failed
    )
}

/**
 * The status line. Waiting for the quiet window and uploading both read "Saving…": to the user it is one step. Nothing
 * is said while inactive or before the first check, and an expired session asks for a sign-in rather than naming an
 * error.
 */
internal fun AutoBackupStatus.toUiText(): UiText? = when (this) {
    AutoBackupStatus.Inactive, AutoBackupStatus.Checking -> null
    AutoBackupStatus.UpToDate -> UiText.StringResource(Res.string.account_backup_auto_status_up_to_date)
    AutoBackupStatus.Pending, AutoBackupStatus.Saving ->
        UiText.StringResource(Res.string.account_backup_auto_status_saving)
    AutoBackupStatus.WaitingForConnection -> UiText.StringResource(Res.string.account_backup_auto_status_offline)
    is AutoBackupStatus.Paused -> when (reason) {
        AutoBackupPauseReason.ACCOUNT_HAS_OTHER_BACKUP ->
            UiText.StringResource(Res.string.account_backup_auto_status_paused_other_backup)
        AutoBackupPauseReason.NOTHING_TO_BACK_UP ->
            UiText.StringResource(Res.string.account_backup_auto_status_paused_empty)
    }
    is AutoBackupStatus.Failed -> if (error == RepositoryError.NotSignedIn) {
        UiText.StringResource(Res.string.account_backup_auto_status_sign_in_again)
    } else {
        UiText.StringResource(Res.string.account_backup_auto_status_problem, error.toUiText())
    }
}
