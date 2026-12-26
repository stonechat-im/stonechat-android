/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.test

import ca.gureet.stonechat.features.appearance.api.FavouritesDisplay
import ca.gureet.stonechat.features.appearance.api.FavouritesSettings
import ca.gureet.stonechat.features.appearance.api.FavouritesSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeFavouritesSettings(
    initial: FavouritesDisplay = FavouritesDisplay(),
) : FavouritesSettings {
    override val display = MutableStateFlow(initial)

    override suspend fun setSize(size: FavouritesSize) {
        display.update { it.copy(size = size) }
    }

    override suspend fun setCount(count: Int) {
        display.update { it.copy(count = count) }
    }
}
