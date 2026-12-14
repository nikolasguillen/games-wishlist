package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A saved game's release-day reminder opt-in. Presence of a row means the reminder is on for [gameId];
 * turning it off deletes the row rather than flipping a flag, so the table only ever holds live opt-ins.
 *
 * @property notifiedForDate The resolved release date a reminder was actually delivered for, `null` until
 * one is. Stored as a date rather than a boolean so a delayed game that already fired can be re-armed once
 * it resolves to a different future date.
 */
@Entity(tableName = ReleaseNotificationEntity.TABLE_NAME)
data class ReleaseNotificationEntity(
    @PrimaryKey val gameId: Int,
    val notifiedForDate: Long? = null
) {
    companion object {
        const val TABLE_NAME = "release_notifications"
    }
}
