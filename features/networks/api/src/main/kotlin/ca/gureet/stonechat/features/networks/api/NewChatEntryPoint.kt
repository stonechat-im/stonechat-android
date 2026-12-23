/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import io.element.android.features.startchat.api.StartChatEntryPoint
import io.element.android.libraries.architecture.FeatureEntryPoint

/**
 * M17: "New chat". Starts a chat with someone on a linked network, through that network's bridge, and leads on to
 * Element's own screen for Matrix users and rooms. With no network linked it is Element's screen straight away.
 *
 * Takes Element's [StartChatEntryPoint.Callback], so it stands in for [StartChatEntryPoint] where the app opens it.
 */
interface NewChatEntryPoint : FeatureEntryPoint {
    fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        callback: StartChatEntryPoint.Callback,
    ): Node
}
