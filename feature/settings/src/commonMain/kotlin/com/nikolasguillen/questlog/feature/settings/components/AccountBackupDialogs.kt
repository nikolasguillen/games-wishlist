package com.nikolasguillen.questlog.feature.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogPreviews
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogTheme
import com.nikolasguillen.questlog.core.designsystem.theme.spacing
import com.nikolasguillen.questlog.core.ui.component.CustomAlertDialog
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.core.ui.resources.cancel
import com.nikolasguillen.questlog.core.ui.resources.got_it
import com.nikolasguillen.questlog.core.ui.resources.retry
import com.nikolasguillen.questlog.feature.settings.model.AccountBackupDialog
import com.nikolasguillen.questlog.feature.settings.model.BackupChoiceUiModel
import com.nikolasguillen.questlog.feature.settings.model.BackupSide
import com.nikolasguillen.questlog.feature.settings.model.CloudOperation
import com.nikolasguillen.questlog.feature.settings.resources.Res
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_consent_confirm
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_consent_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_consent_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_backing_up_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_align
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_align_description
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_later
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_overwrite
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_overwrite_description
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_close
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_delete_confirm
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_delete_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_delete_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_deleting_account_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_empty_confirm
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_empty_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_empty_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_restore_confirm
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_restore_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_restore_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_restoring_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_sign_out_confirm
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_sign_out_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_sign_out_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_signing_in_title
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_signing_out_title
import org.jetbrains.compose.resources.stringResource
import com.nikolasguillen.questlog.core.ui.resources.Res as CoreUiRes

/**
 * The dialog for [dialog]. For a confirmation `onConfirm` runs the action it guards and `onDismiss` closes it and does
 * nothing. A sign-in, sign-out or account deletion has no action to confirm: while it runs nothing can close it, and once it ends its one
 * button, "Got it", is `onDismiss`. The same dialog reports the restore or backup that follows a sign-in, so the user
 * sees one dialog from the tap to the outcome.
 *
 * The choice a sign-in asks for is the one dialog with a state of its own: tapping an option calls
 * [onSelectBackupSide] and nothing else, `onConfirm` runs the selected option, and `onDismiss` ("Decide later", back or
 * a tap outside) writes nothing.
 *
 * A step after a sign-in that failed and can be tried again shows Retry, which is `onConfirm`, and Close, which is
 * `onDismiss`.
 */
@Composable
internal fun AccountBackupDialogs(
    dialog: AccountBackupDialog,
    onSelectBackupSide: (BackupSide) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    when (dialog) {
        AccountBackupDialog.ConfirmRestore -> CustomAlertDialog(
            title = stringResource(Res.string.account_backup_restore_title),
            message = stringResource(Res.string.account_backup_restore_message),
            confirmButtonText = stringResource(Res.string.account_backup_restore_confirm),
            onConfirm = onConfirm,
            dismissButtonText = stringResource(CoreUiRes.string.cancel),
            onDismiss = onDismiss
        )

        AccountBackupDialog.ConfirmEmptyBackup -> CustomAlertDialog(
            title = stringResource(Res.string.account_backup_empty_title),
            message = stringResource(Res.string.account_backup_empty_message),
            confirmButtonText = stringResource(Res.string.account_backup_empty_confirm),
            onConfirm = onConfirm,
            dismissButtonText = stringResource(CoreUiRes.string.cancel),
            onDismiss = onDismiss
        )

        AccountBackupDialog.ConfirmSignOut -> CustomAlertDialog(
            title = stringResource(Res.string.account_backup_sign_out_title),
            message = stringResource(Res.string.account_backup_sign_out_message),
            confirmButtonText = stringResource(Res.string.account_backup_sign_out_confirm),
            onConfirm = onConfirm,
            dismissButtonText = stringResource(CoreUiRes.string.cancel),
            onDismiss = onDismiss
        )

        AccountBackupDialog.ConfirmDeleteAccount -> CustomAlertDialog(
            title = stringResource(Res.string.account_backup_delete_title),
            message = stringResource(Res.string.account_backup_delete_message),
            confirmButtonText = stringResource(Res.string.account_backup_delete_confirm),
            onConfirm = onConfirm,
            dismissButtonText = stringResource(CoreUiRes.string.cancel),
            onDismiss = onDismiss
        )

        AccountBackupDialog.ConfirmAutoBackup -> CustomAlertDialog(
            title = stringResource(Res.string.account_backup_auto_consent_title),
            message = stringResource(Res.string.account_backup_auto_consent_message),
            confirmButtonText = stringResource(Res.string.account_backup_auto_consent_confirm),
            onConfirm = onConfirm,
            dismissButtonText = stringResource(CoreUiRes.string.cancel),
            onDismiss = onDismiss
        )

        is AccountBackupDialog.ChooseBackupSide -> ChooseBackupSideDialog(
            dialog = dialog,
            onSelectBackupSide = onSelectBackupSide,
            onConfirm = onConfirm,
            onDismiss = onDismiss
        )

        is AccountBackupDialog.AccountChange -> AccountChangeDialog(
            dialog = dialog, onConfirm = onConfirm, onDismiss = onDismiss
        )
    }
}

// The confirm button names the selected option, so the tap that writes says what it writes. The content scrolls:
// two options with their consequences do not fit a landscape phone.
@Composable
private fun ChooseBackupSideDialog(
    dialog: AccountBackupDialog.ChooseBackupSide,
    onSelectBackupSide: (BackupSide) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    CustomAlertDialog(
        title = stringResource(Res.string.account_backup_choice_title),
        confirmButtonText = stringResource(
            when (dialog.selected) {
                BackupSide.ALIGN_TO_CLOUD -> Res.string.account_backup_choice_align
                BackupSide.OVERWRITE_CLOUD -> Res.string.account_backup_choice_overwrite
            }
        ),
        onConfirm = onConfirm,
        dismissButtonText = stringResource(Res.string.account_backup_choice_later),
        onDismiss = onDismiss
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
            modifier = Modifier.verticalScroll(rememberScrollState())
        ) {
            Text(text = stringResource(Res.string.account_backup_choice_message))
            BackupChoiceOption(
                title = stringResource(Res.string.account_backup_choice_align),
                description = stringResource(Res.string.account_backup_choice_align_description),
                consequence = dialog.choice.alignConsequence.asString(),
                selected = dialog.selected == BackupSide.ALIGN_TO_CLOUD,
                destructive = false,
                onClick = { onSelectBackupSide(BackupSide.ALIGN_TO_CLOUD) }
            )
            BackupChoiceOption(
                title = stringResource(Res.string.account_backup_choice_overwrite),
                description = stringResource(Res.string.account_backup_choice_overwrite_description),
                consequence = dialog.choice.overwriteConsequence.asString(),
                selected = dialog.selected == BackupSide.OVERWRITE_CLOUD,
                destructive = true,
                onClick = { onSelectBackupSide(BackupSide.OVERWRITE_CLOUD) }
            )
        }
    }
}

@Composable
private fun AccountChangeDialog(
    dialog: AccountBackupDialog.AccountChange,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val outcome = dialog.outcome
    val retryable = outcome != null && dialog.canRetry
    CustomAlertDialog(
        title = stringResource(
            when (dialog.operation) {
                CloudOperation.SIGN_IN -> Res.string.account_backup_signing_in_title
                CloudOperation.RESTORE -> Res.string.account_backup_restoring_title
                CloudOperation.BACK_UP -> Res.string.account_backup_backing_up_title
                CloudOperation.DELETE_ACCOUNT -> Res.string.account_backup_deleting_account_title
                else -> Res.string.account_backup_signing_out_title
            }
        ),
        confirmButtonText = when {
            outcome == null -> ""
            retryable -> stringResource(CoreUiRes.string.retry)
            else -> stringResource(CoreUiRes.string.got_it)
        },
        onConfirm = if (retryable) onConfirm else onDismiss,
        dismissButtonText = if (retryable) stringResource(Res.string.account_backup_close) else "",
        // Back and a tap outside ask to dismiss too; while it runs they are ignored.
        onDismiss = if (outcome == null) ({}) else onDismiss
    ) {
        if (outcome == null) {
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LinearWavyProgressIndicator(
                    trackColor = MaterialTheme.colorScheme.primary.copy(
                        alpha = 0.5f
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Text(text = outcome.asString())
        }
    }
}

@QuestLogPreviews
@Composable
private fun ConfirmRestoreDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.ConfirmRestore,
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun ConfirmEmptyBackupDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.ConfirmEmptyBackup,
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun ConfirmSignOutDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.ConfirmSignOut,
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@QuestLogPreviews
@Composable
private fun ConfirmDeleteAccountDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.ConfirmDeleteAccount,
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun ConfirmAutoBackupDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.ConfirmAutoBackup,
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@QuestLogPreviews
@Composable
private fun SigningInDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.AccountChange(CloudOperation.SIGN_IN),
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun DeletingAccountDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.AccountChange(CloudOperation.DELETE_ACCOUNT),
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun SignedOutDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.AccountChange(
                operation = CloudOperation.SIGN_OUT,
                outcome = UiText.DynamicString("You are signed out.")
            ), onSelectBackupSide = {}, onConfirm = {}, onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun RestoringDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.AccountChange(CloudOperation.RESTORE),
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun RestoredDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.AccountChange(
                operation = CloudOperation.RESTORE,
                outcome = UiText.DynamicString("Your backup is back on this device: 30 games in 4 lists.")
            ), onSelectBackupSide = {}, onConfirm = {}, onDismiss = {})
    }
}

private val previewChoice = BackupChoiceUiModel(
    alignConsequence = UiText.DynamicString("Deletes from this device: 12 games, 3 lists and 2 owned platforms."),
    overwriteConsequence = UiText.DynamicString(
        "Deletes from your account: the backup of 30 games and 4 lists made on 3 Dec 2026, 18:20."
    )
)

@QuestLogPreviews
@Composable
private fun ChooseAlignToCloudDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.ChooseBackupSide(previewChoice),
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun ChooseOverwriteCloudDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.ChooseBackupSide(previewChoice, selected = BackupSide.OVERWRITE_CLOUD),
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun BackingUpDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.AccountChange(CloudOperation.BACK_UP),
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}

@QuestLogPreviews
@Composable
private fun RetryableFailureDialogPreview() {
    QuestLogTheme {
        AccountBackupDialogs(
            dialog = AccountBackupDialog.AccountChange(
                operation = CloudOperation.SIGN_IN,
                outcome = UiText.DynamicString(
                    "You are signed in, but your backup couldn't be checked. Check your connection and try again."
                ),
                canRetry = true
            ),
            onSelectBackupSide = {},
            onConfirm = {},
            onDismiss = {})
    }
}
