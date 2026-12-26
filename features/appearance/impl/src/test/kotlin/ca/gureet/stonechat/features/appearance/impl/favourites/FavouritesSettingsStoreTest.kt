/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.favourites

import ca.gureet.stonechat.features.appearance.api.FavouritesDisplay
import ca.gureet.stonechat.features.appearance.api.FavouritesSize
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class FavouritesSettingsStoreTest {
    @Test
    fun `the size is automatic and eight favourites show by default`() = runTest {
        val store = FavouritesSettingsStore(FakePreferenceDataStoreFactory())
        assertThat(store.display.first()).isEqualTo(FavouritesDisplay(size = FavouritesSize.Automatic, count = 8))
    }

    @Test
    fun `the settings are stored`() = runTest {
        val store = FavouritesSettingsStore(FakePreferenceDataStoreFactory())
        store.setSize(FavouritesSize.Large)
        store.setCount(16)
        assertThat(store.display.first()).isEqualTo(FavouritesDisplay(size = FavouritesSize.Large, count = 16))
    }

    @Test
    fun `a number that is not offered reads as the default`() = runTest {
        val store = FavouritesSettingsStore(FakePreferenceDataStoreFactory())
        store.setCount(1000)
        assertThat(store.display.first().count).isEqualTo(FavouritesDisplay.DEFAULT_COUNT)
    }
}
