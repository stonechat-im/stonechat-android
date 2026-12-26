/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.operation.push
import com.bumble.appyx.navmodel.backstack.operation.replace
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.features.startchat.api.StartChatEntryPoint
import io.element.android.libraries.architecture.BackstackView
import io.element.android.libraries.architecture.BaseFlowNode
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import kotlinx.parcelize.Parcelize

/**
 * M17: New chat. The linked networks first, with Element's screen for Matrix behind its chip. With no network linked,
 * Element's screen is all there is.
 */
@ContributesNode(SessionScope::class)
@AssistedInject
class NewChatFlowNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val startChatEntryPoint: StartChatEntryPoint,
    session: NetworksSession,
) : BaseFlowNode<NewChatFlowNode.NavTarget>(
    backstack = BackStack(
        initialElement = if (session.registry.networks.value.any { it.logins.isNotEmpty() }) NavTarget.Networks else NavTarget.Matrix,
        savedStateMap = buildContext.savedStateMap,
    ),
    buildContext = buildContext,
    plugins = plugins,
) {
    sealed interface NavTarget : Parcelable {
        @Parcelize
        data object Networks : NavTarget

        /** Element's Start chat: Matrix users, rooms and invites. */
        @Parcelize
        data object Matrix : NavTarget
    }

    private val callback: StartChatEntryPoint.Callback = callback()

    override fun resolve(navTarget: NavTarget, buildContext: BuildContext): Node = when (navTarget) {
        NavTarget.Networks -> createNode<NewChatNode>(
            buildContext = buildContext,
            plugins = listOf(
                object : NewChatNode.Callback {
                    override fun openMatrix() = backstack.push(NavTarget.Matrix)

                    override fun onNothingToOffer() = backstack.replace(NavTarget.Matrix)

                    override fun onRoomReady(roomId: RoomId) = callback.onRoomCreated(roomId.toRoomIdOrAlias(), emptyList())
                }
            ),
        )
        NavTarget.Matrix -> startChatEntryPoint.createNode(parentNode = this, buildContext = buildContext, callback = callback)
    }

    @Composable
    override fun View(modifier: Modifier) {
        BackstackView(modifier = modifier)
    }
}
