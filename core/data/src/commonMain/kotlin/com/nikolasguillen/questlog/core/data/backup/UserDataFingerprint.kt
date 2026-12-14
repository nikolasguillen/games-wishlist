package com.nikolasguillen.questlog.core.data.backup

import com.nikolasguillen.questlog.core.database.userdata.UserDataFingerprintRows

/**
 * A 64-bit summary of everything a backup carries, so "did the user's data change since the last backup?" is one
 * comparison instead of a diff.
 *
 * The rows are first written as a canonical string, so that two reads of the same data agree whatever order the
 * database returned them in:
 * - each collection is sorted by its id;
 * - fields are separated by [FIELD_SEPARATOR] and records by [RECORD_SEPARATOR], control characters that cannot come
 *   from user text, and each section is tagged so a record cannot slide from one section into the next;
 * - a `null` is written as [NULL_TOKEN], never as an empty string, so "no cover" and "an empty cover path" differ.
 *
 * The hash needs no cryptographic strength. A collision only delays a backup until the next change, and the previous
 * backup stays intact, so no data can be lost by one.
 */
internal fun UserDataFingerprintRows.fingerprint(): Long {
    val canonical = buildString {
        section("L")
        lists.sortedBy { it.id }.forEach { list ->
            record(list.id, list.name, list.description, list.icon?.name, list.coverImagePath)
        }
        section("D")
        record(defaultListId)
        section("M")
        memberships.sortedWith(compareBy({ it.gameId }, { it.listId })).forEach { record(it.gameId, it.listId) }
        section("P")
        ownedPlatformIds.sorted().forEach { record(it) }
        section("G")
        savedGames.sortedBy { it.id }.forEach { game ->
            record(game.id, game.status?.name, game.priority, game.notes)
        }
    }
    return fnv1a64(canonical.encodeToByteArray())
}

/** 64-bit FNV-1a over [bytes]. Exposed for the known-vector test. */
internal fun fnv1a64(bytes: ByteArray): Long {
    var hash = FNV_OFFSET_BASIS
    for (byte in bytes) {
        hash = hash xor (byte.toULong() and 0xFFuL)
        hash *= FNV_PRIME
    }
    return hash.toLong()
}

private fun StringBuilder.section(tag: String) {
    append(SECTION_SEPARATOR).append(tag)
}

private fun StringBuilder.record(vararg fields: Any?) {
    append(RECORD_SEPARATOR)
    fields.forEachIndexed { index, field ->
        if (index > 0) append(FIELD_SEPARATOR)
        if (field == null) append(NULL_TOKEN) else append(field.toString())
    }
}

private const val FNV_OFFSET_BASIS = 0xcbf29ce484222325uL
private const val FNV_PRIME = 0x100000001b3uL

private const val SECTION_SEPARATOR = '\u001D'
private const val RECORD_SEPARATOR = '\u001E'
private const val FIELD_SEPARATOR = '\u001F'
private const val NULL_TOKEN = '\u0000'
