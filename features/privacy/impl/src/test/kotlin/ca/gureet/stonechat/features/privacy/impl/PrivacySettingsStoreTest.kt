/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import ca.gureet.stonechat.features.privacy.api.AutoLock
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import io.element.android.libraries.sessionstorage.test.observer.FakeSessionObserver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PrivacySettingsStoreTest {
    @Test
    fun `hide in recents is on and auto-lock is two minutes by default`() = runTest {
        val store = PrivacySettingsStore(FakePreferenceDataStoreFactory(), FakeSessionObserver())
        assertThat(store.hideInRecents.first()).isTrue()
        assertThat(store.autoLock.first()).isEqualTo(AutoLock.Minutes2)
    }

    @Test
    fun `the settings are stored`() = runTest {
        val store = PrivacySettingsStore(FakePreferenceDataStoreFactory(), FakeSessionObserver())
        store.setHideInRecents(false)
        store.setAutoLock(AutoLock.Immediately)
        assertThat(store.hideInRecents.first()).isFalse()
        assertThat(store.autoLock.first()).isEqualTo(AutoLock.Immediately)
        store.setHideInRecents(true)
        assertThat(store.hideInRecents.first()).isTrue()
    }

    // Neon audit M13-14.
    @Test
    fun `the settings go back to their defaults when the last session is deleted`() = runTest {
        val observer = FakeSessionObserver()
        val store = PrivacySettingsStore(FakePreferenceDataStoreFactory(), observer)
        store.setHideInRecents(false)
        store.setAutoLock(AutoLock.Immediately)
        observer.onSessionDeleted("@user:example.org", wasLastSession = true)
        assertThat(store.hideInRecents.first()).isTrue()
        assertThat(store.autoLock.first()).isEqualTo(AutoLock.Minutes2)
    }

    @Test
    fun `the settings stay when another session remains`() = runTest {
        val observer = FakeSessionObserver()
        val store = PrivacySettingsStore(FakePreferenceDataStoreFactory(), observer)
        store.setHideInRecents(false)
        store.setAutoLock(AutoLock.Immediately)
        observer.onSessionDeleted("@user:example.org", wasLastSession = false)
        assertThat(store.hideInRecents.first()).isFalse()
        assertThat(store.autoLock.first()).isEqualTo(AutoLock.Immediately)
    }
}
