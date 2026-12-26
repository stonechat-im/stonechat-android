/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.api

import kotlinx.coroutines.flow.Flow

/** How big the inbox's favourites are. */
enum class FavouritesSize {
    /** The inbox picks the number in a row from how many favourites there are, with avatars as big as the row allows. */
    Automatic,

    /** Up to five in a row. */
    Small,

    /** Up to four in a row. */
    Medium,

    /** Up to three in a row. */
    Large,
}

/** The user's choice for the inbox's favourites area. */
data class FavouritesDisplay(
    val size: FavouritesSize = FavouritesSize.Automatic,
    /** At most this many favourites are shown; one of [COUNT_OPTIONS]. */
    val count: Int = DEFAULT_COUNT,
) {
    companion object {
        const val DEFAULT_COUNT = 8
        const val MAX_COUNT = 16
        val COUNT_OPTIONS = listOf(4, DEFAULT_COUNT, 12, MAX_COUNT)
    }
}

/** Set on the Appearance screen, read by the inbox. */
interface FavouritesSettings {
    val display: Flow<FavouritesDisplay>

    suspend fun setSize(size: FavouritesSize)

    /** A [count] that is not one of [FavouritesDisplay.COUNT_OPTIONS] reads back as the default. */
    suspend fun setCount(count: Int)
}
