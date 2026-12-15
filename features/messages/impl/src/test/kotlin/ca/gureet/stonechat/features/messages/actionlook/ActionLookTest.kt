/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.actionlook

import androidx.compose.ui.graphics.Color
import ca.gureet.stonechat.compound.StonechatGraphite
import ca.gureet.stonechat.compound.StonechatStone
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ActionLookTest {
    @Test
    fun `the tint alone is stronger than the tint over a blur`() {
        assertThat(actionScrimAlpha(blurSupported = false)).isGreaterThan(actionScrimAlpha(blurSupported = true))
    }

    @Test
    fun `the tint is never invisible and never opaque`() {
        listOf(true, false).forEach { blur ->
            listOf(true, false).forEach { light ->
                assertThat(actionScrimAlpha(blur, isLight = light)).isGreaterThan(0.25f)
                assertThat(actionScrimAlpha(blur, isLight = light)).isLessThan(1f)
            }
        }
    }

    @Test
    fun `the scrim colour carries the alpha`() {
        assertThat(actionScrimColor(blurSupported = true).alpha).isWithin(0.01f).of(actionScrimAlpha(true))
        assertThat(actionScrimColor(blurSupported = false).alpha).isWithin(0.01f).of(actionScrimAlpha(false))
    }

    @Test
    fun `A01-15 - the dark tint is graphite and the light tint is the light ink, both lighter over a blur`() {
        assertThat(actionScrimColor(blurSupported = true).copy(alpha = 1f)).isEqualTo(StonechatGraphite.canvas)
        assertThat(actionScrimColor(blurSupported = true, isLight = true).copy(alpha = 1f)).isEqualTo(StonechatStone.gray1400)
        assertThat(actionScrimAlpha(blurSupported = true, isLight = true)).isLessThan(actionScrimAlpha(blurSupported = false, isLight = true))
        // A light chat is not pushed back as hard as a dark one.
        assertThat(actionScrimAlpha(blurSupported = false, isLight = true)).isLessThan(actionScrimAlpha(blurSupported = false))
    }

    @Test
    fun `A01-15 - the light tint follows the base colour it is given`() {
        val base = Color(0xFF102030)
        assertThat(actionScrimColor(blurSupported = false, isLight = true, lightBase = base).copy(alpha = 1f)).isEqualTo(base)
    }
}
