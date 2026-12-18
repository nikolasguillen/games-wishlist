package com.nikolasguillen.questlog.feature.settings.model

import androidx.compose.runtime.Immutable
import com.nikolasguillen.questlog.core.ui.model.UiText

/**
 * What each option of the choice deletes, with the counts known for its side.
 *
 * @property alignConsequence what "Align to cloud" deletes from the device: its games, lists and owned platforms.
 * @property overwriteConsequence what "Overwrite cloud" deletes from the account: the backup's games and lists, and when
 * it was made. The backup's owned platforms are not known without downloading it, so they are not named.
 */
@Immutable
internal data class BackupChoiceUiModel(
    val alignConsequence: UiText,
    val overwriteConsequence: UiText
)
