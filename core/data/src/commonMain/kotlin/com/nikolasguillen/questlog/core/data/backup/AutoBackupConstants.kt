package com.nikolasguillen.questlog.core.data.backup

import kotlin.time.Duration.Companion.seconds

/**
 * How long the data must stay unchanged before an automatic backup runs, so a burst of changes is one backup
 * (FR-003).
 */
internal val AUTO_BACKUP_QUIET_WINDOW = 5.seconds

/**
 * The longest an automatic backup waits after the first pending change, however long the changes keep coming, so an
 * unbroken run is still backed up about once a minute (FR-004).
 */
internal val AUTO_BACKUP_MAX_WAIT = 60.seconds
