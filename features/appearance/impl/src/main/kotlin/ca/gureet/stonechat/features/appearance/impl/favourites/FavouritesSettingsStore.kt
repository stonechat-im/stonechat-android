/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.favourites

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import ca.gureet.stonechat.features.appearance.api.FavouritesDisplay
import ca.gureet.stonechat.features.appearance.api.FavouritesSettings
import ca.gureet.stonechat.features.appearance.api.FavouritesSize
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val sizeKey = stringPreferencesKey("size")
private val countKey = intPreferencesKey("count")

/**
 * The favourites settings, in a DataStore made through Element's factory (file `stonechat_favourites`). One instance for
 * the app: a DataStore file must have one owner. Like the theme, they are the device's, and stay after a sign-out.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class FavouritesSettingsStore(
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
) : FavouritesSettings {
    private val store = preferenceDataStoreFactory.create("stonechat_favourites")

    override val display: Flow<FavouritesDisplay> = store.data
        .map { prefs ->
            FavouritesDisplay(
                size = FavouritesSize.entries.firstOrNull { it.name == prefs[sizeKey] } ?: FavouritesSize.Automatic,
                count = prefs[countKey]?.takeIf { it in FavouritesDisplay.COUNT_OPTIONS } ?: FavouritesDisplay.DEFAULT_COUNT,
            )
        }
        .distinctUntilChanged()

    override suspend fun setSize(size: FavouritesSize) {
        store.edit { it[sizeKey] = size.name }
    }

    override suspend fun setCount(count: Int) {
        store.edit { it[countKey] = count }
    }
}
