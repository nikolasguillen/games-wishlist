package com.nikolasguillen.questlog.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.nikolasguillen.questlog.core.model.DiscoverLane

/**
 * The freshness stamp for one generic Discover lane. A row exists only after a successful fetch — an
 * empty-but-successful fetch still writes one, so an empty lane is not re-fetched on every open.
 */
@Entity(tableName = DiscoverLaneCacheEntity.TABLE_NAME)
data class DiscoverLaneCacheEntity(
    @PrimaryKey val lane: DiscoverLane,
    val fetchedAt: Long
) {
    companion object {
        const val TABLE_NAME = "discover_lane_cache"
    }
}
