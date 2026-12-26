/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.NetworksSessionStarter
import ca.gureet.stonechat.features.networks.impl.client.BridgeChatApi
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import timber.log.Timber

private const val TAG = "StonechatBridges"

/** What the New chat screen needs from the session, so that its presenter can be tested with a fake. */
internal interface NewChatBackend {
    val networks: StateFlow<List<Network>>
    val chatApi: BridgeChatApi

    /** Makes sure the session may call [bridgeUrl]: it only calls bridges the homeserver listed in this run. */
    suspend fun ensureListed(bridgeUrl: String)

    /** Joins the room of a chat the bridge just gave, when the user is not in it yet. False when that did not work. */
    suspend fun enterRoom(roomId: RoomId): Boolean
}

/** [NewChatBackend] over the session's [NetworksSession]. */
internal class SessionNewChatBackend(
    private val session: NetworksSession,
    private val matrixClient: MatrixClient,
    private val starter: NetworksSessionStarter,
) : NewChatBackend {
    override val networks: StateFlow<List<Network>> get() = session.registry.networks
    override val chatApi: BridgeChatApi get() = session.provisioningClient

    override suspend fun ensureListed(bridgeUrl: String) {
        if (!session.discoveredBridges.contains(bridgeUrl)) session.registry.refresh()
    }

    override suspend fun enterRoom(roomId: RoomId): Boolean {
        val entered = joinChatRoom(matrixClient, roomId)
        if (entered) {
            // The network's badge and title of the new chat: asked for now, not at the inbox's next look.
            session.roomOrigins.resolve(listOf(roomId))
            starter.requestRefresh()
        }
        return entered
    }
}

private val JOIN_RETRY_DELAYS_MS = listOf(500L, 1_500L, 3_000L)

/**
 * The user is invited to a chat the bridge made, or already in it (double puppeting, or an old chat). Joining is tried a
 * few times, because the invite can take a moment to reach the homeserver's view. The room ID comes from the user's own
 * bridge, over the call the user just made.
 */
internal suspend fun joinChatRoom(matrixClient: MatrixClient, roomId: RoomId): Boolean {
    suspend fun isJoined() = matrixClient.getRoomInfo(roomId).getOrNull()?.currentUserMembership == CurrentUserMembership.JOINED
    if (isJoined()) return true
    var attempt = 0
    while (true) {
        if (matrixClient.joinRoom(roomId).isSuccess || isJoined()) return true
        val pause = JOIN_RETRY_DELAYS_MS.getOrNull(attempt++) ?: break
        delay(pause)
    }
    Timber.tag(TAG).w("could not join the chat the bridge made")
    return false
}
