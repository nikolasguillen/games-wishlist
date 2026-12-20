package com.nikolasguillen.questlog.core.model

/**
 * What the device holds, in the scope of a backup, so it can be set against the account's [BackupInfo].
 *
 * @property gameCount how many saved games the device holds, by the same rule as the backup's `gameCount`: a game in a
 * list, or with a status or a priority.
 * @property listCount how many lists the device holds, the default wishlist included, as in the backup's `listCount`.
 * @property ownedPlatformCount how many platforms the user declared they own. The cloud side has no such count.
 * @property hasUserData whether the device holds anything the user made. The only "no data" rule: it inherits the
 * limit `docs/tech-debt.md` lists for the seeded default list, which counts as no data even when renamed.
 */
data class LocalDataSummary(
    val gameCount: Int,
    val listCount: Int,
    val ownedPlatformCount: Int,
    val hasUserData: Boolean
)
