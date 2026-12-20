package com.nikolasguillen.questlog.feature.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogPreviews
import com.nikolasguillen.questlog.core.designsystem.theme.QuestLogTheme
import com.nikolasguillen.questlog.core.designsystem.theme.spacing

/**
 * One option of the choice a sign-in asks for when both sides hold data: its name, what it does and what it deletes.
 * A tap only selects it, announced as a radio button; the dialog's confirm button is what runs the copy. The
 * consequence is drawn in the error colour when [destructive], since that option deletes the cloud copy.
 */
@Composable
internal fun BackupChoiceOption(
    title: String,
    description: String,
    consequence: String,
    selected: Boolean,
    destructive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = MaterialTheme.spacing.small)
    ) {
        // The row handles the tap, so the button itself is not a second click target.
        RadioButton(selected = selected, onClick = null)
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = consequence,
                style = MaterialTheme.typography.bodySmall,
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@QuestLogPreviews
@Composable
private fun BackupChoiceOptionPreview() {
    QuestLogTheme {
        Column {
            BackupChoiceOption(
                title = "Align to cloud",
                description = "Put your backup on this device.",
                consequence = "Deletes from this device: 12 games, 3 lists and 2 owned platforms.",
                selected = true,
                destructive = false,
                onClick = {}
            )
            BackupChoiceOption(
                title = "Overwrite cloud",
                description = "Save this device's data as your backup.",
                consequence = "Deletes from your account: the backup of 30 games and 4 lists made on 3 Dec 2026, 18:20.",
                selected = false,
                destructive = true,
                onClick = {}
            )
        }
    }
}
