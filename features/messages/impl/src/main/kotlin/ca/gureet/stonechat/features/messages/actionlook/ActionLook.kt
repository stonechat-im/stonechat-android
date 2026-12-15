/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.actionlook

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.compound.StonechatGraphite
import ca.gureet.stonechat.compound.StonechatStone
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.modifiers.blurCompat
import io.element.android.libraries.designsystem.modifiers.canUseBlur

/** How strongly the chat behind the action sheet is blurred when the sheet is open. */
internal val ActionBackdropBlurRadius: Dp = 8.dp

/**
 * Opacity of the tint over the chat. With the blur the chat is already softened, so the tint is lighter; without it
 * (Android 11 and older cannot blur, and a list that is not blurred) the tint alone has to push the chat to the back.
 * Dark is graphite at 45% and 72%. Audit A01-15: light is the light mockup's ink at 28% and 34%, a lighter tint over a
 * light chat; a graphite one would turn it grey.
 */
internal fun actionScrimAlpha(blurSupported: Boolean, isLight: Boolean = false): Float = when {
    isLight -> if (blurSupported) 0.28f else 0.34f
    else -> if (blurSupported) 0.45f else 0.72f
}

/**
 * The scrim colour of the action sheet, for the active theme.
 *
 * @param blurBehind the chat behind the sheet is blurred (see [actionBackdrop]), so the tint can be the lighter one.
 */
@Composable
fun actionScrimColor(blurBehind: Boolean = true): Color = actionScrimColor(
    blurSupported = blurBehind && canUseBlur(),
    isLight = ElementTheme.colors.isLight,
    lightBase = MaterialTheme.colorScheme.scrim,
)

internal fun actionScrimColor(
    blurSupported: Boolean,
    isLight: Boolean = false,
    lightBase: Color = StonechatStone.gray1400,
): Color = (if (isLight) lightBase else StonechatGraphite.canvas).copy(alpha = actionScrimAlpha(blurSupported, isLight))

/** Softens the timeline while the action sheet is showing. A no-op below Android 12; the scrim carries the effect there. */
@Composable
fun Modifier.actionBackdrop(active: Boolean): Modifier {
    // Audit A01-24: with no blur to animate there is nothing to recompose for, on Android 11 and older.
    if (!canUseBlur()) return this
    val radius by animateDpAsState(targetValue = if (active) ActionBackdropBlurRadius else 0.dp, label = "actionBackdropBlur")
    return blurCompat(radius)
}

/** The line in the action sheet that names the network the message was sent on, e.g. "Sent on WhatsApp". */
@Composable
fun actionSentOnLine(networkName: String): String = stringResource(R.string.screen_stonechat_action_sent_on, networkName)
