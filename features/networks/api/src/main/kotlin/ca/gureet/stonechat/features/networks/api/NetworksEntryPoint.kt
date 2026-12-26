/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import io.element.android.libraries.architecture.FeatureEntryPoint
import io.element.android.libraries.matrix.api.core.RoomId

/** Opens the Networks screen: the bridges on the user's server, and connecting to them. */
interface NetworksEntryPoint : FeatureEntryPoint {
    fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        callback: Callback,
    ): Node

    interface Callback : Plugin {
        /** Opens a chat over the Networks screen, so that Back comes back to it: the chat with a bridge's bot. */
        fun openRoom(roomId: RoomId)
    }

    /**
     * M9: "Choose your networks", the grid shown on first run and from the empty inbox. Tapping a network goes on to
     * its sign-in and comes back. [FirstRunCallback.onDone] is called when the user taps Skip for now or Done.
     */
    fun createFirstRunNode(
        parentNode: Node,
        buildContext: BuildContext,
        callback: FirstRunCallback,
    ): Node

    interface FirstRunCallback : Plugin {
        fun onDone()
    }
}
