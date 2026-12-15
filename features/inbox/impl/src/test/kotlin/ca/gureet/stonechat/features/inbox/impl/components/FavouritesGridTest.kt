/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FavouritesGridTest {
    @Test
    fun `with room for four cells, a cell and its avatar keep their size`() {
        // 304 dp is a 320 dp screen inside the grid's side padding.
        assertThat(favouriteCellWidth(304.dp)).isEqualTo(76.dp)
        assertThat(favouriteAvatarSize(76.dp)).isEqualTo(FAVOURITE_AVATAR_SIZE)
        // A wider screen does not grow the cell: the cells spread apart instead.
        assertThat(favouriteCellWidth(800.dp)).isEqualTo(76.dp)
    }

    @Test
    fun `without room, the cells share the width and the avatar shrinks with its cell`() {
        // A window 240 dp wide, less the side padding: four cells of 56 dp.
        val cell = favouriteCellWidth(224.dp)
        assertThat(cell).isEqualTo(56.dp)
        assertThat(cell * 4).isAtMost(224.dp)
        assertThat(favouriteAvatarSize(cell).value).isWithin(0.01f).of(60f * 56f / 76f)
        // The avatar is never wider than its cell.
        assertThat(favouriteAvatarSize(cell)).isLessThan(cell)
    }
}
