package com.nikolasguillen.questlog.feature.settings.model

import androidx.compose.runtime.Immutable
import com.nikolasguillen.questlog.core.ui.model.UiText

/**
 * The automatic backup section of the account screen.
 *
 * @property enabled whether the switch is on.
 * @property status where the automatic backup stands; `null` when there is nothing to say yet, or it is off.
 * @property isProblem whether [status] needs the user's attention (a pause or a failure), which tints it.
 */
@Immutable
internal data class AutoBackupUiModel(
    val enabled: Boolean,
    val status: UiText?,
    val isProblem: Boolean
)
