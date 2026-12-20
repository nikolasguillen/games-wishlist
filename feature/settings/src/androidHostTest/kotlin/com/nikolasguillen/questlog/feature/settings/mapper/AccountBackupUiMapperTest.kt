package com.nikolasguillen.questlog.feature.settings.mapper

import com.nikolasguillen.questlog.core.common.DateUtils
import com.nikolasguillen.questlog.core.model.BackupInfo
import com.nikolasguillen.questlog.core.model.LocalDataSummary
import com.nikolasguillen.questlog.core.model.SignInBackupDecision
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.feature.settings.resources.Res
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_align_consequence
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_choice_overwrite_consequence
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_overwritten_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_restored_message
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_summary_games
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_summary_lists
import com.nikolasguillen.questlog.feature.settings.resources.account_backup_summary_platforms
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Instant

/**
 * Covers the texts that follow a sign-in: what each option of the choice deletes, with the counts of its own side and
 * no platform count for the cloud, and what a restore or an overwrite left behind. Quantities pass through unchanged,
 * so the plural form is the resource's business, 0 and 1 included.
 */
class AccountBackupUiMapperTest {

    private val cloud =
        BackupInfo(createdAt = Instant.fromEpochMilliseconds(1_750_000_000_000L), listCount = 4, gameCount = 30)
    private val local = LocalDataSummary(gameCount = 12, listCount = 3, ownedPlatformCount = 2, hasUserData = true)

    private fun games(count: Int) = UiText.PluralResource(Res.plurals.account_backup_summary_games, count, count)
    private fun lists(count: Int) = UiText.PluralResource(Res.plurals.account_backup_summary_lists, count, count)
    private fun platforms(count: Int) =
        UiText.PluralResource(Res.plurals.account_backup_summary_platforms, count, count)

    @Test
    fun `aligning to the cloud names the device's games, lists and owned platforms`() {
        val choice = SignInBackupDecision.AskUser(local = local, cloud = cloud).toBackupChoiceUiModel()

        assertEquals(
            UiText.StringResource(Res.string.account_backup_choice_align_consequence, games(12), lists(3), platforms(2)),
            choice.alignConsequence
        )
    }

    @Test
    fun `overwriting the cloud names the backup's games and lists and its date, and no platforms`() {
        val choice = SignInBackupDecision.AskUser(local = local, cloud = cloud).toBackupChoiceUiModel()

        assertEquals(
            UiText.StringResource(
                Res.string.account_backup_choice_overwrite_consequence,
                games(30),
                lists(4),
                DateUtils.formatDateTime(cloud.createdAt)
            ),
            choice.overwriteConsequence
        )
    }

    @Test
    fun `the restored and overwritten texts carry the games then the lists`() {
        assertEquals(
            UiText.StringResource(Res.string.account_backup_restored_message, games(30), lists(4)),
            cloud.toRestoredUiText()
        )
        assertEquals(
            UiText.StringResource(Res.string.account_backup_overwritten_message, games(30), lists(4)),
            cloud.toOverwrittenUiText()
        )
    }

    @Test
    fun `quantities of one and zero pass through unchanged`() {
        val choice = SignInBackupDecision.AskUser(
            local = LocalDataSummary(gameCount = 1, listCount = 1, ownedPlatformCount = 0, hasUserData = true),
            cloud = cloud.copy(gameCount = 0, listCount = 1)
        ).toBackupChoiceUiModel()

        assertEquals(
            UiText.StringResource(Res.string.account_backup_choice_align_consequence, games(1), lists(1), platforms(0)),
            choice.alignConsequence
        )
        assertEquals(
            UiText.StringResource(
                Res.string.account_backup_choice_overwrite_consequence,
                games(0),
                lists(1),
                DateUtils.formatDateTime(cloud.createdAt)
            ),
            choice.overwriteConsequence
        )
    }
}
