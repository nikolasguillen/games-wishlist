package com.nikolasguillen.questlog.core.data.settings

import com.nikolasguillen.questlog.core.data.scheduler.InMemoryPreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupPreferenceStoreImplTest {

    private val store = AutoBackupPreferenceStoreImpl(InMemoryPreferencesDataStore())

    @Test
    fun `before any write the switch is off and no consent is recorded`() = runTest {
        assertFalse(store.observeAutoBackupEnabled().first())
        assertFalse(store.observeConsentAccepted().first())
    }

    @Test
    fun `turning it on also records the consent`() = runTest {
        store.setAutoBackupEnabled(true)

        assertTrue(store.observeAutoBackupEnabled().first())
        assertTrue(store.observeConsentAccepted().first())
    }

    @Test
    fun `turning it off keeps the consent`() = runTest {
        store.setAutoBackupEnabled(true)

        store.setAutoBackupEnabled(false)

        assertFalse(store.observeAutoBackupEnabled().first())
        assertTrue(store.observeConsentAccepted().first())
    }

    @Test
    fun `turning it off before it was ever on records no consent`() = runTest {
        store.setAutoBackupEnabled(false)

        assertFalse(store.observeConsentAccepted().first())
    }
}
