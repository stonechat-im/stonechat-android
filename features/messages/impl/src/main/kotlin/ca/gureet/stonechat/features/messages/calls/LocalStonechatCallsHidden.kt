/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.calls

import androidx.compose.runtime.compositionLocalOf

/**
 * Neon audit M13-7: true where the chat screens hide the way into a call (the timeline's Join button). The default is false, so
 * Element's own views and tests are unchanged; `MessagesNode` and `ThreadedMessagesNode` provide `StonechatHidden.ELEMENT_CALL`.
 */
@Suppress("CompositionLocalAllowlist") // A parameter would have to pass through many of Element's views.
val LocalStonechatCallsHidden = compositionLocalOf { false }
