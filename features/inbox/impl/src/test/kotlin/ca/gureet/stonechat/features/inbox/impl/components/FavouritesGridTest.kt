/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.appearance.api.FavouritesSize
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The grid's width inside its side padding on a 411 dp and a 360 dp wide phone. */
private val PHONE = 395.dp
private val SMALL_PHONE = 344.dp

/** A 240 dp window (split screen). */
private val SPLIT_SCREEN = 224.dp

class FavouritesGridTest {
    private fun columns(size: FavouritesSize, count: Int, available: Dp = PHONE) = favouritesLayout(size, count, available).columns

    @Test
    fun `automatic - favourites that fit in one row share its width`() {
        assertThat((1..4).map { columns(FavouritesSize.Automatic, it) }).containsExactly(1, 2, 3, 4).inOrder()
        assertThat(favouritesLayout(FavouritesSize.Automatic, 1, PHONE).cellWidth).isEqualTo(PHONE)
        assertThat(favouritesLayout(FavouritesSize.Automatic, 2, PHONE).avatarSize).isEqualTo(96.dp)
    }

    @Test
    fun `automatic - with more rows, three or four to a row, whichever fills them better`() {
        assertThat(listOf(5, 6, 9).map { columns(FavouritesSize.Automatic, it) }).containsExactly(3, 3, 3).inOrder()
        assertThat(listOf(7, 8, 10, 12, 16).map { columns(FavouritesSize.Automatic, it) }).containsExactly(4, 4, 4, 4, 4).inOrder()
    }

    @Test
    fun `automatic - avatars are bigger than the old 60 dp on a small phone`() {
        assertThat(favouritesLayout(FavouritesSize.Automatic, 8, SMALL_PHONE).avatarSize).isEqualTo(70.dp)
    }

    @Test
    fun `a chosen size sets the most to a row and the biggest avatar`() {
        assertThat(columns(FavouritesSize.Small, 16)).isEqualTo(5)
        assertThat(columns(FavouritesSize.Medium, 16)).isEqualTo(4)
        assertThat(columns(FavouritesSize.Large, 16)).isEqualTo(3)
        assertThat(favouritesLayout(FavouritesSize.Small, 16, PHONE).avatarSize).isEqualTo(56.dp)
        assertThat(favouritesLayout(FavouritesSize.Medium, 16, PHONE).avatarSize).isEqualTo(72.dp)
        assertThat(favouritesLayout(FavouritesSize.Large, 16, PHONE).avatarSize).isEqualTo(96.dp)
        // Fewer than a row's worth still share the width.
        assertThat(columns(FavouritesSize.Small, 2)).isEqualTo(2)
    }

    @Test
    fun `a wide window gets more to a row`() {
        assertThat(columns(FavouritesSize.Large, 16, 784.dp)).isEqualTo(6)
        assertThat(columns(FavouritesSize.Medium, 16, 784.dp)).isEqualTo(7)
    }

    @Test
    fun `a narrow window keeps four to a row and the avatars shrink with their cells`() {
        FavouritesSize.entries.forEach { size ->
            val layout = favouritesLayout(size, 8, SPLIT_SCREEN)
            assertThat(layout.columns).isEqualTo(if (size == FavouritesSize.Large) 3 else 4)
            assertThat(layout.avatarSize).isLessThan(layout.cellWidth)
        }
        assertThat(favouritesLayout(FavouritesSize.Automatic, 8, SPLIT_SCREEN).avatarSize).isEqualTo(40.dp)
    }

    @Test
    fun `an empty grid does not divide by zero`() {
        assertThat(columns(FavouritesSize.Automatic, 0)).isEqualTo(1)
    }

    @Test
    fun `the badge and dot move in as the avatar grows, and not at 60 dp`() {
        assertThat(favouriteCornerInset(60.dp)).isEqualTo(0.dp)
        assertThat(favouriteCornerInset(96.dp).value).isWithin(0.01f).of(5.26f)
    }
}
