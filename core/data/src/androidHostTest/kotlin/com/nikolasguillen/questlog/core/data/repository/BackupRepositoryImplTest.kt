package com.nikolasguillen.questlog.core.data.repository

import com.nikolasguillen.questlog.core.cloud.error.CloudException
import com.nikolasguillen.questlog.core.cloud.model.CloudProvider
import com.nikolasguillen.questlog.core.cloud.model.CloudUser
import com.nikolasguillen.questlog.core.cloud.model.BackupManifestDocument
import com.nikolasguillen.questlog.core.cloud.model.BackupPartDocument
import com.nikolasguillen.questlog.core.cloud.model.BackupStreamDocument
import com.nikolasguillen.questlog.core.common.AppVersionProvider
import com.nikolasguillen.questlog.core.data.backup.BACKUP_FORMAT_VERSION
import com.nikolasguillen.questlog.core.data.backup.MAX_BACKUP_PARTS
import com.nikolasguillen.questlog.core.data.backup.fingerprint
import com.nikolasguillen.questlog.core.data.backup.joinParts
import com.nikolasguillen.questlog.core.data.backup.model.BackupSnapshot
import com.nikolasguillen.questlog.core.data.cloud.FakeCloudAuth
import com.nikolasguillen.questlog.core.data.cloud.FakeCloudBackupStore
import com.nikolasguillen.questlog.core.data.local.FakeBackupSyncDao
import com.nikolasguillen.questlog.core.data.local.FakeWishlistCoverImageStorage
import com.nikolasguillen.questlog.core.data.mapper.toFingerprintRows
import com.nikolasguillen.questlog.core.database.dao.UserDataDao
import com.nikolasguillen.questlog.core.database.entity.BackupSyncRecordEntity
import com.nikolasguillen.questlog.core.database.entity.GameEntity
import com.nikolasguillen.questlog.core.database.entity.GameListCrossRef
import com.nikolasguillen.questlog.core.database.entity.ListEntity
import com.nikolasguillen.questlog.core.database.entity.PlatformEntity
import com.nikolasguillen.questlog.core.database.relation.GameWithAllDetails
import com.nikolasguillen.questlog.core.database.userdata.UserDataRows
import com.nikolasguillen.questlog.core.model.AppResult
import com.nikolasguillen.questlog.core.model.AutoBackupOutcome
import com.nikolasguillen.questlog.core.model.BackupComparison
import com.nikolasguillen.questlog.core.model.BackupInfo
import com.nikolasguillen.questlog.core.model.GameStatus
import com.nikolasguillen.questlog.core.model.GameStatus.COMPLETED
import com.nikolasguillen.questlog.core.model.LocalDataSummary
import com.nikolasguillen.questlog.core.model.RepositoryError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.runs
import io.mockk.slot
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Instant

class BackupRepositoryImplTest {

    private val signedIn = CloudUser(uid = "uid-1", email = "ada@example.com", providers = setOf(CloudProvider.GOOGLE))
    private val auth = FakeCloudAuth(initial = signedIn)
    private val store = FakeCloudBackupStore()
    private val covers = FakeWishlistCoverImageStorage()
    private val dao = mockk<UserDataDao>()
    private val syncDao = FakeBackupSyncDao()
    // Unconfined, so the sign-out watcher a deletion starts runs in place; a test that needs to drive it passes its
    // own scope.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val now = Instant.fromEpochMilliseconds(1_750_000_000_000L)

    private val rows = UserDataRows(
        lists = listOf(
            ListEntity(id = 1, name = "Wishlist", description = "Default"),
            ListEntity(id = 2, name = "Co-op", description = "With friends", coverImagePath = "/covers/a.jpg")
        ),
        defaultListId = 1,
        memberships = listOf(GameListCrossRef(gameId = 7, listId = 2)),
        ownedPlatformIds = emptyList(),
        ownedPlatforms = emptyList(),
        savedGames = listOf(
            GameWithAllDetails(
                game = GameEntity(
                    id = 7, name = "Hades", description = "Roguelike", released = null, backgroundImage = null,
                    rating = 90.0, metacritic = null, gameTypeId = 0, notes = "", priority = null,
                    status = GameStatus.COMPLETED, url = null
                ),
                platformRefs = emptyList(), genres = emptyList(), companyRefs = emptyList(),
                relatedGames = emptyList(), engines = emptyList(), artworks = emptyList()
            )
        )
    )

    private fun repository(scope: CoroutineScope = appScope) = BackupRepositoryImpl(
        cloudAuth = auth,
        cloudBackupStore = store,
        userDataDao = dao,
        backupSyncDao = syncDao,
        scope = scope,
        coverStorage = covers,
        appVersionProvider = object : AppVersionProvider { override val versionName = "1.0" },
        clock = object : Clock { override fun now() = this@BackupRepositoryImplTest.now },
        json = json
    )

    private fun givenRows() {
        coEvery { dao.readUserData() } returns rows
        covers.files["/covers/a.jpg"] = byteArrayOf(1, 2, 3, 4)
    }

    @Test
    fun `every part is written before the manifest and the manifest is written last`() = runTest {
        givenRows()

        val result = repository().backUp()

        assertTrue(result is AppResult.Success)
        val calls = store.calls
        val manifestAt = calls.indexOf("writeManifest")
        assertTrue(manifestAt > 0)
        assertEquals(2, calls.count { it.startsWith("writePart:") }) // the data stream and one cover
        assertTrue(calls.withIndex().filter { it.value.startsWith("writePart:") }.all { it.index < manifestAt })
        assertEquals("readManifest", calls.first())
        // Only the best-effort sweep may follow the commit point.
        assertTrue(calls.drop(manifestAt + 1).all { it == "listPartIds" || it == "deleteParts" })
    }

    @Test
    fun `the manifest describes the streams and the parts hold the snapshot and the cover`() = runTest {
        givenRows()

        val info = (repository().backUp() as AppResult.Success).data

        val manifest = store.manifests.getValue("uid-1")
        assertEquals(BACKUP_FORMAT_VERSION, manifest.formatVersion)
        assertEquals(2, manifest.listCount)
        assertEquals(1, manifest.gameCount)
        assertEquals(BackupInfo(createdAt = now, listCount = 2, gameCount = 1), info)
        assertEquals(listOf("data", "cover-2"), manifest.streams.map { it.name })

        val dataStream = manifest.streams.first()
        val snapshot = json.decodeFromString(
            BackupSnapshot.serializer(),
            dataStream.partIds.map { store.parts.getValue(it).data }
                .joinParts(dataStream.byteLength).decodeToString()
        )
        assertEquals(listOf(1L, 2L), snapshot.lists.map { it.id })
        assertTrue(snapshot.lists[1].hasCover)
        assertEquals("COMPLETED", snapshot.games.single().status)

        val coverStream = manifest.streams[1]
        val coverBytes = coverStream.partIds.map { store.parts.getValue(it).data }.joinParts(coverStream.byteLength)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), coverBytes)
    }

    @Test
    fun `a failed part write leaves the manifest unwritten and reports the mapped error`() = runTest {
        givenRows()
        store.failWriteNumber = 2

        val result = repository().backUp()

        assertEquals(RepositoryError.NoNetwork, (result as AppResult.Failure).error)
        assertFalse("writeManifest" in store.calls)
        assertNull(store.manifests["uid-1"])
    }

    @Test
    fun `parts the new manifest does not list are deleted after the commit`() = runTest {
        givenRows()
        store.parts["old-data-0"] = BackupPartDocument("old", "data", 0, "AAAA")

        repository().backUp()

        assertFalse("old-data-0" in store.parts)
        assertEquals(2, store.parts.size)
        assertTrue("deleteParts" in store.calls)
    }

    @Test
    fun `a failing sweep still returns success`() = runTest {
        givenRows()
        store.parts["old-data-0"] = BackupPartDocument("old", "data", 0, "AAAA")
        store.failDeleteParts = true

        val result = repository().backUp()

        assertTrue(result is AppResult.Success)
        assertTrue("writeManifest" in store.calls)
    }

    @Test
    fun `a collection that needs more than the maximum number of parts is refused before anything is written`() = runTest {
        coEvery { dao.readUserData() } returns rows
        // 21 MB of cover is about 28 million base64 characters: 41 parts, one more than a backup may have.
        covers.files["/covers/a.jpg"] = ByteArray(21_000_000)

        val result = repository().backUp()

        assertEquals(RepositoryError.BackupTooLarge, (result as AppResult.Failure).error)
        assertTrue(MAX_BACKUP_PARTS < 42)
        assertTrue(store.calls.none { it.startsWith("writePart") || it == "writeManifest" })
    }

    @Test
    fun `signed out returns not signed in without touching the store`() = runTest {
        auth.user.value = null

        val backUp = repository().backUp()
        val info = repository().getBackupInfo()

        assertEquals(RepositoryError.NotSignedIn, (backUp as AppResult.Failure).error)
        assertEquals(RepositoryError.NotSignedIn, (info as AppResult.Failure).error)
        assertTrue(store.calls.isEmpty())
    }

    @Test
    fun `offline fails at the first read and writes nothing`() = runTest {
        givenRows()
        store.readManifestFailure = CloudException.Connectivity()

        val result = repository().backUp()

        assertEquals(RepositoryError.NoNetwork, (result as AppResult.Failure).error)
        assertEquals(listOf("readManifest"), store.calls)
    }

    @Test
    fun `getBackupInfo is null when there is no manifest`() = runTest {
        val result = repository().getBackupInfo()

        assertNull((result as AppResult.Success).data)
    }

    @Test
    fun `getBackupInfo maps the manifest`() = runTest {
        store.manifests["uid-1"] = BackupManifestDocument(
            snapshotId = "s", formatVersion = 1, createdAtEpochMillis = 1_750_000_000_000L, appVersion = "1.0",
            listCount = 3, gameCount = 20, streams = listOf(BackupStreamDocument("data", 0, emptyList()))
        )

        val result = repository().getBackupInfo()

        assertEquals(BackupInfo(createdAt = now, listCount = 3, gameCount = 20), (result as AppResult.Success).data)
    }

    @Test
    fun `hasLocalUserData delegates to the dao`() = runTest {
        coEvery { dao.hasUserData() } returns true
        assertTrue(repository().hasLocalUserData())

        coEvery { dao.hasUserData() } returns false
        assertFalse(repository().hasLocalUserData())
    }

    @Test
    fun `two concurrent backups run one after the other`() = runTest {
        givenRows()
        store.readManifestDelayMillis = 100
        val repository = repository()

        launch { repository.backUp() }
        launch { repository.backUp() }
        advanceUntilIdle()

        assertEquals(2, store.calls.count { it == "readManifest" })
        assertEquals(1, store.maxInFlightReads)
        assertEquals(2, store.calls.count { it == "writeManifest" })
    }

    // ---- restore ----

    /** A second device: its own database and cover files, sharing only the cloud store with the one that backed up. */
    private inner class RestoringDevice {
        val covers = FakeWishlistCoverImageStorage()
        val dao = mockk<UserDataDao>()
        val syncDao = FakeBackupSyncDao(initialPaired = setOf("uid-other"))
        val replaced = slot<UserDataRows>()
        val recorded = slot<BackupSyncRecordEntity>()
        val repository = BackupRepositoryImpl(
            cloudAuth = auth,
            cloudBackupStore = store,
            userDataDao = dao,
            backupSyncDao = syncDao,
            scope = appScope,
            coverStorage = covers,
            appVersionProvider = object : AppVersionProvider { override val versionName = "1.0" },
            clock = object : Clock { override fun now() = this@BackupRepositoryImplTest.now },
            json = json
        )

        init {
            coEvery { dao.readCoverPaths() } returns emptyList()
            // The real DAO writes the record inside the same transaction; the fake DAO plays that part.
            coEvery { dao.replaceUserData(capture(replaced), capture(recorded)) } coAnswers {
                syncDao.recordRestore(secondArg())
            }
        }
    }

    private suspend fun backUpFirst() {
        givenRows()
        repository().backUp()
        store.calls.clear()
    }

    @Test
    fun `restore without a backup returns not found and reads no part`() = runTest {
        val device = RestoringDevice()

        val result = device.repository.restore()

        assertEquals(RepositoryError.BackupNotFound, (result as AppResult.Failure).error)
        assertTrue(store.calls.none { it.startsWith("readPart") })
        coVerify(exactly = 0) { device.dao.replaceUserData(any(), any()) }
    }

    @Test
    fun `restore of a newer format is refused before any part is read`() = runTest {
        backUpFirst()
        store.manifests["uid-1"] = store.manifests.getValue("uid-1").copy(formatVersion = BACKUP_FORMAT_VERSION + 1)
        val device = RestoringDevice()

        val result = device.repository.restore()

        assertEquals(RepositoryError.BackupFromNewerVersion, (result as AppResult.Failure).error)
        assertTrue(store.calls.none { it.startsWith("readPart") })
        coVerify(exactly = 0) { device.dao.replaceUserData(any(), any()) }
    }

    @Test
    fun `a missing part is unreadable and changes nothing`() = runTest {
        backUpFirst()
        val cover = store.manifests.getValue("uid-1").streams.last()
        store.parts.remove(cover.partIds.first())
        val device = RestoringDevice()

        val result = device.repository.restore()

        assertEquals(RepositoryError.BackupUnreadable, (result as AppResult.Failure).error)
        coVerify(exactly = 0) { device.dao.replaceUserData(any(), any()) }
        assertTrue(device.covers.files.isEmpty())
    }

    @Test
    fun `a stream whose length differs from the manifest is unreadable`() = runTest {
        backUpFirst()
        val manifest = store.manifests.getValue("uid-1")
        store.manifests["uid-1"] = manifest.copy(
            streams = manifest.streams.map { if (it.name == "data") it.copy(byteLength = it.byteLength + 1) else it }
        )
        val device = RestoringDevice()

        val result = device.repository.restore()

        assertEquals(RepositoryError.BackupUnreadable, (result as AppResult.Failure).error)
        coVerify(exactly = 0) { device.dao.replaceUserData(any(), any()) }
    }

    @Test
    fun `a part from another snapshot is unreadable`() = runTest {
        backUpFirst()
        val partId = store.manifests.getValue("uid-1").streams.first().partIds.first()
        store.parts[partId] = store.parts.getValue(partId).copy(snapshotId = "stale")
        val device = RestoringDevice()

        val result = device.repository.restore()

        assertEquals(RepositoryError.BackupUnreadable, (result as AppResult.Failure).error)
    }

    @Test
    fun `a failing transaction deletes the imported covers and returns the error`() = runTest {
        backUpFirst()
        val device = RestoringDevice()
        coEvery { device.dao.replaceUserData(any(), any()) } throws IllegalStateException("disk full")

        val result = device.repository.restore()

        assertTrue((result as AppResult.Failure).error is RepositoryError.Unknown)
        assertEquals(1, device.covers.imported.size)
        assertTrue(device.covers.files.isEmpty())
    }

    @Test
    fun `restore replaces the data, sweeps first and deletes the old covers last`() = runTest {
        backUpFirst()
        val device = RestoringDevice()
        coEvery { device.dao.readCoverPaths() } returns listOf("/covers/old.jpg")
        device.covers.files["/covers/old.jpg"] = byteArrayOf(9)

        val result = device.repository.restore()

        assertEquals(BackupInfo(createdAt = now, listCount = 2, gameCount = 1), (result as AppResult.Success).data)
        val rows = device.replaced.captured
        assertEquals(listOf(1L, 2L), rows.lists.map { it.id })
        assertEquals(1L, rows.defaultListId)
        assertEquals(COMPLETED, rows.savedGames.single().game.status)
        val importedPath = device.covers.imported.single()
        assertEquals(importedPath, rows.lists[1].coverImagePath)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), device.covers.files.getValue(importedPath))

        val calls = device.covers.calls
        assertEquals("deleteAllExcept", calls.first())
        assertTrue(calls.indexOf("import") < calls.indexOf("delete:/covers/old.jpg"))
        assertFalse("/covers/old.jpg" in device.covers.files)
        assertTrue(importedPath in device.covers.files)
    }

    @Test
    fun `restore hands the owned platforms back to the database`() = runTest {
        val ps5 = PlatformEntity(id = 167, name = "PlayStation 5", abbreviation = "PS5", generation = 9, category = 1, platformFamily = 1)
        val switch = PlatformEntity(id = 130, name = "Nintendo Switch", abbreviation = "Switch", generation = 8, category = 5, platformFamily = 5)
        val withOwned = rows.copy(ownedPlatformIds = listOf(167, 130), ownedPlatforms = listOf(ps5, switch))
        coEvery { dao.readUserData() } returns withOwned
        covers.files["/covers/a.jpg"] = byteArrayOf(1, 2, 3, 4)
        repository().backUp()
        store.calls.clear()
        val device = RestoringDevice()

        val result = device.repository.restore()

        assertTrue(result is AppResult.Success)
        assertEquals(listOf(167, 130), device.replaced.captured.ownedPlatformIds)
        assertEquals(listOf(ps5, switch), device.replaced.captured.ownedPlatforms)
    }

    @Test
    fun `restore signed out returns not signed in without touching the store`() = runTest {
        auth.user.value = null
        val device = RestoringDevice()

        val result = device.repository.restore()

        assertEquals(RepositoryError.NotSignedIn, (result as AppResult.Failure).error)
        assertTrue(store.calls.isEmpty())
    }

    @Test
    fun `restore and backup never overlap`() = runTest {
        backUpFirst()
        store.readManifestDelayMillis = 100
        val device = RestoringDevice()
        coEvery { device.dao.readUserData() } returns rows

        // One repository, as the app has: its lock is what keeps the two operations apart.
        launch { device.repository.backUp() }
        launch { device.repository.restore() }
        advanceUntilIdle()

        assertEquals(1, store.maxInFlightReads)
        assertEquals(2, store.calls.count { it == "readManifest" })
    }

    @Test
    fun `deleteBackup deletes every part and then the manifest`() = runTest {
        backUpFirst()
        store.parts["stale-part"] = BackupPartDocument(snapshotId = "old", stream = "data", index = 0, data = "x")
        store.calls.clear()

        val result = repository().deleteBackup()

        assertEquals(AppResult.success(Unit), result)
        assertEquals(listOf("listPartIds", "deleteParts", "deleteManifest"), store.calls)
        assertTrue(store.parts.isEmpty())
        assertTrue(store.manifests.isEmpty())
    }

    @Test
    fun `a failing part delete stops before the manifest is deleted`() = runTest {
        backUpFirst()
        store.failDeleteParts = true

        val result = repository().deleteBackup()

        assertEquals(RepositoryError.NoNetwork, (result as AppResult.Failure).error)
        assertFalse("deleteManifest" in store.calls)
        assertEquals(setOf("uid-1"), store.manifests.keys)
    }

    @Test
    fun `deleteBackup with no backup still succeeds`() = runTest {
        val result = repository().deleteBackup()

        assertEquals(AppResult.success(Unit), result)
        assertEquals(listOf("listPartIds", "deleteManifest"), store.calls)
    }

    @Test
    fun `deleteBackup signed out returns not signed in without touching the store`() = runTest {
        auth.user.value = null

        val result = repository().deleteBackup()

        assertEquals(RepositoryError.NotSignedIn, (result as AppResult.Failure).error)
        assertTrue(store.calls.isEmpty())
    }

    @Test
    fun `restore records what it restored and makes its account the only paired one`() = runTest {
        backUpFirst()
        val device = RestoringDevice()

        device.repository.restore()

        val expected = BackupSyncRecordEntity(
            accountId = "uid-1",
            fingerprint = device.replaced.captured.toFingerprintRows().fingerprint(),
            createdAtEpochMillis = now.toEpochMilliseconds(),
            listCount = 2,
            gameCount = 1
        )
        assertEquals(expected, device.recorded.captured)
        assertEquals(expected, device.syncDao.record.value)
        assertEquals(setOf("uid-1"), device.syncDao.paired)
    }

    // ---- the device's record and pairing ----

    private val uploadedFingerprint get() = rows.toFingerprintRows().fingerprint()

    private fun recordOf(accountId: String, fingerprint: Long = uploadedFingerprint) = BackupSyncRecordEntity(
        accountId = accountId, fingerprint = fingerprint, createdAtEpochMillis = 1L, listCount = 1, gameCount = 1
    )

    /** The device holds [rows]: the light read and the emptiness check agree with them. */
    private fun givenDeviceData(hasUserData: Boolean = true) {
        givenRows()
        coEvery { dao.readUserDataFingerprintRows() } returns rows.toFingerprintRows()
        coEvery { dao.hasUserData() } returns hasUserData
    }

    /** Some other device's backup already in the account. */
    private fun givenExistingBackup() {
        store.manifests["uid-1"] = BackupManifestDocument(
            snapshotId = "theirs", formatVersion = 1, createdAtEpochMillis = 1L, appVersion = "1.0",
            listCount = 9, gameCount = 50, streams = emptyList()
        )
    }

    @Test
    fun `a manual backup records the uploaded data and pairs the account`() = runTest {
        givenRows()

        repository().backUp()

        assertEquals(
            BackupSyncRecordEntity(
                accountId = "uid-1", fingerprint = uploadedFingerprint,
                createdAtEpochMillis = now.toEpochMilliseconds(), listCount = 2, gameCount = 1
            ),
            syncDao.record.value
        )
        assertEquals(setOf("uid-1"), syncDao.paired)
    }

    @Test
    fun `a failed manual backup records nothing`() = runTest {
        givenRows()
        store.failWriteNumber = 1

        repository().backUp()

        assertNull(syncDao.record.value)
        assertTrue(syncDao.paired.isEmpty())
    }

    @Test
    fun `automatic signed out is not signed in and touches nothing`() = runTest {
        auth.user.value = null

        val result = repository().backUpAutomatically()

        assertEquals(RepositoryError.NotSignedIn, (result as AppResult.Failure).error)
        assertTrue(store.calls.isEmpty())
    }

    @Test
    fun `automatic with data equal to the record is already up to date and reaches no server`() = runTest {
        givenDeviceData()
        syncDao.record.value = recordOf("uid-1")
        syncDao.paired += "uid-1"

        val result = repository().backUpAutomatically()

        assertEquals(AppResult.success(AutoBackupOutcome.AlreadyUpToDate), result)
        assertTrue(store.calls.isEmpty())
    }

    @Test
    fun `automatic with the same data recorded for another account is not up to date`() = runTest {
        givenDeviceData()
        syncDao.record.value = recordOf("uid-other")
        syncDao.paired += "uid-1"

        val result = repository().backUpAutomatically()

        assertTrue((result as AppResult.Success).data is AutoBackupOutcome.BackedUp)
    }

    @Test
    fun `automatic on an empty device backs up nothing`() = runTest {
        givenDeviceData(hasUserData = false)
        syncDao.paired += "uid-1"

        val result = repository().backUpAutomatically()

        assertEquals(AppResult.success(AutoBackupOutcome.NothingToBackUp), result)
        assertTrue(store.calls.none { it.startsWith("write") })
    }

    @Test
    fun `automatic on an unpaired device never replaces the account's backup`() = runTest {
        givenDeviceData()
        givenExistingBackup()

        val result = repository().backUpAutomatically()

        assertEquals(AppResult.success(AutoBackupOutcome.NotPaired), result)
        assertEquals(listOf("readManifest"), store.calls)
        assertEquals("theirs", store.manifests.getValue("uid-1").snapshotId)
        assertTrue(syncDao.paired.isEmpty())
    }

    @Test
    fun `automatic on an unpaired device backs up and pairs when the account has no backup`() = runTest {
        givenDeviceData()

        val result = repository().backUpAutomatically()

        val info = ((result as AppResult.Success).data as AutoBackupOutcome.BackedUp).info
        assertEquals(BackupInfo(createdAt = now, listCount = 2, gameCount = 1), info)
        assertTrue("writeManifest" in store.calls)
        assertEquals(setOf("uid-1"), syncDao.paired)
        assertEquals(uploadedFingerprint, syncDao.record.value?.fingerprint)
    }

    @Test
    fun `automatic on a paired device replaces the account's backup`() = runTest {
        givenDeviceData()
        givenExistingBackup()
        syncDao.paired += "uid-1"
        syncDao.record.value = recordOf("uid-1", fingerprint = 42L)

        val result = repository().backUpAutomatically()

        assertTrue((result as AppResult.Success).data is AutoBackupOutcome.BackedUp)
        assertEquals("readManifest", store.calls.first())
        assertTrue(store.manifests.getValue("uid-1").snapshotId != "theirs")
        assertEquals(uploadedFingerprint, syncDao.record.value?.fingerprint)
    }

    @Test
    fun `automatic offline fails with no network and leaves the record alone`() = runTest {
        givenDeviceData()
        syncDao.paired += "uid-1"
        val before = recordOf("uid-1", fingerprint = 42L)
        syncDao.record.value = before
        store.readManifestFailure = CloudException.Connectivity()

        val result = repository().backUpAutomatically()

        assertEquals(RepositoryError.NoNetwork, (result as AppResult.Failure).error)
        assertEquals(listOf("readManifest"), store.calls)
        assertEquals(before, syncDao.record.value)
    }

    @Test
    fun `an automatic backup that waited behind a manual one of the same data does nothing`() = runTest {
        givenDeviceData()
        store.readManifestDelayMillis = 100
        val repository = repository()

        var automatic: AppResult<AutoBackupOutcome>? = null
        launch { repository.backUp() }
        launch { automatic = repository.backUpAutomatically() }
        advanceUntilIdle()

        assertEquals(AppResult.success(AutoBackupOutcome.AlreadyUpToDate), automatic)
        assertEquals(1, store.calls.count { it == "writeManifest" })
    }

    @Test
    fun `after its backup is deleted the account is unpaired, forgotten and refused`() = runTest {
        givenDeviceData()
        syncDao.paired += "uid-1"
        syncDao.record.value = recordOf("uid-1", fingerprint = 42L)
        val repository = repository()

        repository.deleteBackup()
        val result = repository.backUpAutomatically()

        assertEquals(RepositoryError.NotSignedIn, (result as AppResult.Failure).error)
        assertTrue(syncDao.paired.isEmpty())
        assertNull(syncDao.record.value)
        assertFalse("writeManifest" in store.calls)
    }

    @Test
    fun `signing out after a deletion lets the account back up again once it signs back in`() = runTest {
        givenDeviceData()
        val repository = repository(scope = backgroundScope)
        repository.deleteBackup()
        runCurrent()

        auth.user.value = null
        runCurrent()
        auth.user.value = signedIn
        val result = repository.backUpAutomatically()

        assertTrue((result as AppResult.Success).data is AutoBackupOutcome.BackedUp)
    }

    @Test
    fun `signing out leaves the pairing in place`() = runTest {
        givenRows()
        val repository = repository()
        repository.backUp()

        auth.user.value = null
        auth.user.value = signedIn

        assertEquals(setOf("uid-1"), syncDao.paired)
    }

    @Test
    fun `pending changes compare the device's data with the record for this account`() = runTest {
        givenDeviceData()
        val repository = repository()

        assertTrue("no record", repository.hasPendingChanges())

        syncDao.record.value = recordOf("uid-other")
        assertTrue("another account's record", repository.hasPendingChanges())

        syncDao.record.value = recordOf("uid-1", fingerprint = 42L)
        assertTrue("a different fingerprint", repository.hasPendingChanges())

        syncDao.record.value = recordOf("uid-1")
        assertFalse("the same fingerprint", repository.hasPendingChanges())

        auth.user.value = null
        assertFalse("signed out", repository.hasPendingChanges())
    }

    @Test
    fun `the last backup is shown only for the signed-in account`() = runTest {
        val repository = repository()
        syncDao.record.value = recordOf("uid-1").copy(createdAtEpochMillis = now.toEpochMilliseconds(), listCount = 2)

        assertEquals(BackupInfo(createdAt = now, listCount = 2, gameCount = 1), repository.observeLastBackup().first())

        syncDao.record.value = recordOf("uid-other")
        assertNull(repository.observeLastBackup().first())

        syncDao.record.value = recordOf("uid-1")
        auth.user.value = null
        assertNull(repository.observeLastBackup().first())
    }

    // ---- comparing with the cloud ----

    @Test
    fun `compareWithCloud signed out is not signed in and touches nothing`() = runTest {
        auth.user.value = null

        val result = repository().compareWithCloud()

        assertEquals(RepositoryError.NotSignedIn, (result as AppResult.Failure).error)
        assertTrue(store.calls.isEmpty())
        assertTrue(syncDao.pairingQueries.isEmpty())
    }

    @Test
    fun `compareWithCloud offline fails before anything local is read`() = runTest {
        store.readManifestFailure = CloudException.Connectivity()

        val result = repository().compareWithCloud()

        assertEquals(RepositoryError.NoNetwork, (result as AppResult.Failure).error)
        assertEquals(listOf("readManifest"), store.calls)
        assertTrue(syncDao.pairingQueries.isEmpty())
        coVerify(exactly = 0) { dao.hasUserData() }
        coVerify(exactly = 0) { dao.readUserDataFingerprintRows() }
    }

    @Test
    fun `compareWithCloud has no cloud side when the account has no backup`() = runTest {
        givenDeviceData()

        val comparison = (repository().compareWithCloud() as AppResult.Success).data

        assertNull(comparison.cloud)
    }

    @Test
    fun `compareWithCloud maps the account's backup`() = runTest {
        givenDeviceData()
        givenExistingBackup()

        val comparison = (repository().compareWithCloud() as AppResult.Success).data

        assertEquals(
            BackupInfo(createdAt = Instant.fromEpochMilliseconds(1L), listCount = 9, gameCount = 50),
            comparison.cloud
        )
    }

    @Test
    fun `compareWithCloud counts only the signed-in account's pairing`() = runTest {
        givenDeviceData()
        givenExistingBackup()
        val repository = repository()

        syncDao.paired += "uid-other"
        assertFalse((repository.compareWithCloud() as AppResult.Success).data.pairedWithAccount)

        syncDao.paired += "uid-1"
        assertTrue((repository.compareWithCloud() as AppResult.Success).data.pairedWithAccount)
        assertEquals(listOf("uid-1", "uid-1"), syncDao.pairingQueries)
    }

    @Test
    fun `compareWithCloud counts the device's games, lists and owned platforms`() = runTest {
        coEvery { dao.readUserDataFingerprintRows() } returns
                rows.copy(ownedPlatformIds = listOf(6, 48, 167)).toFingerprintRows()
        coEvery { dao.hasUserData() } returns true

        val local = (repository().compareWithCloud() as AppResult.Success).data.local

        assertEquals(LocalDataSummary(gameCount = 1, listCount = 2, ownedPlatformCount = 3, hasUserData = true), local)
    }

    @Test
    fun `compareWithCloud takes the emptiness of the device from the dao`() = runTest {
        givenDeviceData(hasUserData = false)

        val local = (repository().compareWithCloud() as AppResult.Success).data.local

        assertFalse(local.hasUserData)
        assertEquals(2, local.listCount)
    }

    @Test
    fun `compareWithCloud writes nothing on either side`() = runTest {
        givenDeviceData()
        givenExistingBackup()
        val before = recordOf("uid-other")
        syncDao.record.value = before

        repository().compareWithCloud()

        assertEquals(listOf("readManifest"), store.calls)
        assertEquals("theirs", store.manifests.getValue("uid-1").snapshotId)
        assertEquals(before, syncDao.record.value)
        assertTrue(syncDao.recordedBackups.isEmpty())
        assertTrue(syncDao.paired.isEmpty())
        coVerify(exactly = 0) { dao.replaceUserData(any(), any()) }
    }

    @Test
    fun `compareWithCloud waits for a running backup and sees its result`() = runTest {
        givenDeviceData()
        store.readManifestDelayMillis = 100
        val repository = repository()

        var comparison: AppResult<BackupComparison>? = null
        launch { repository.backUp() }
        launch { comparison = repository.compareWithCloud() }
        advanceUntilIdle()

        val seen = (comparison as AppResult.Success).data
        assertEquals(BackupInfo(createdAt = now, listCount = 2, gameCount = 1), seen.cloud)
        assertTrue(seen.pairedWithAccount)
        assertEquals(1, store.maxInFlightReads)
    }
}
