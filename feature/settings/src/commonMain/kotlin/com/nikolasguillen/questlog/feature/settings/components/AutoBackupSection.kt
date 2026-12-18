package com.nikolasguillen.questlog.feature.settings.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogPreviews
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogTheme
import com.nikolasguillen.questlog.core.designsystem.theme.spacing
import com.nikolasguillen.questlog.core.ui.component.CustomContentCard
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.settings.model.AutoBackupUiModel
import com.nikolasguillen.questlog.feature.settings.resources.Res
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_auto_title
import org.jetbrains.compose.resources.stringResource

/**
 * The automatic backup switch and where it stands. A pause or a failure is tinted, since it means the cloud copy has
 * stopped following the device; nothing here ever interrupts the user, it is only read.
 */
@Composable
internal fun AutoBackupSection(
    model: AutoBackupUiModel,
    onEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    CustomContentCard(
        title = stringResource(Res.string.account_backup_auto_title),
        titleAction = { Switch(checked = model.enabled, onCheckedChange = onEnabledChange) },
        modifier = modifier.fillMaxWidth()
    ) {
        model.status?.let { status ->
            Text(
                text = status.asString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (model.isProblem) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(top = MaterialTheme.spacing.small)
            )
        }
    }
}

@QuestLogPreviews
@Composable
private fun AutoBackupSectionUpToDatePreview() {
    QuestLogTheme {
        AutoBackupSection(
            model = AutoBackupUiModel(enabled = true, status = UiText.DynamicString("Up to date"), isProblem = false),
            onEnabledChange = {}
        )
    }
}

@QuestLogPreviews
@Composable
private fun AutoBackupSectionPausedPreview() {
    QuestLogTheme {
        AutoBackupSection(
            model = AutoBackupUiModel(
                enabled = true,
                status = UiText.DynamicString(
                    "Paused: this account already has a backup. Restore it, or tap Back up now to replace it."
                ),
                isProblem = true
            ),
            onEnabledChange = {}
        )
    }
}

@QuestLogPreviews
@Composable
private fun AutoBackupSectionOffPreview() {
    QuestLogTheme {
        AutoBackupSection(
            model = AutoBackupUiModel(enabled = false, status = null, isProblem = false),
            onEnabledChange = {}
        )
    }
}
