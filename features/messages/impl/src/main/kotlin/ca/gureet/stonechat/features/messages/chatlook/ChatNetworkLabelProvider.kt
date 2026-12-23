/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.chatlook

import androidx.compose.ui.tooling.preview.PreviewParameterProvider

/** 0 a group on a network, 1 a direct chat on a network, 2 a chat outside every network (Element's look). */
internal class ChatNetworkLabelProvider : PreviewParameterProvider<ChatNetworkLabel?> {
    override val values: Sequence<ChatNetworkLabel?>
        get() = sequenceOf(
            ChatNetworkLabel(networkName = "WhatsApp", peopleCount = 4),
            ChatNetworkLabel(networkName = "WhatsApp", peopleCount = null),
            null,
        )
}
