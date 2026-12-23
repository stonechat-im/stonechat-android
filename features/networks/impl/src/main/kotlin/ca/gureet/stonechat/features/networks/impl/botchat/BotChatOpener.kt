/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.botchat

import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.toRoomIdOrNull
import ca.gureet.stonechat.features.networks.impl.di.NetworksBackend
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import timber.log.Timber

private const val TAG = "StonechatBridges"

/** Finds the chat with a bridge's bot, where the bot's commands are typed. */
internal fun interface BotChatOpener {
    /** The room to open for the bot of the bridge at [bridgeUrl], or null when there is none and none could be made. */
    suspend fun open(bridgeUrl: String): RoomId?
}

/**
 * [BotChatOpener] over the session.
 *
 * A bridge takes a command without its prefix in one chat only, the user's "management room", so that one is opened.
 * When the bridge says there is none, a new direct chat with the bot is made, and the bridge makes it the management
 * room. When the bridge does not answer, the chat known from before is opened.
 */
internal class DefaultBotChatOpener(
    private val backend: NetworksBackend,
    private val matrixClient: MatrixClient,
) : BotChatOpener {
    override suspend fun open(bridgeUrl: String): RoomId? {
        // The session only calls bridges the homeserver listed in this run of the app.
        if (!backend.isListed(bridgeUrl)) backend.refresh()
        val network = backend.networks.value.firstOrNull { it.bridgeUrl == bridgeUrl } ?: return null
        val botUserId = network.botUserId ?: return null
        return when (val answer = backend.whoami(bridgeUrl)) {
            is BridgeResult.Success -> {
                val managementRoomId = answer.value.managementRoomId?.toRoomIdOrNull()
                when {
                    managementRoomId == null -> newChat(botUserId)
                    enter(managementRoomId) -> managementRoomId
                    // The bridge still counts a room the user can no longer enter: a new one would not replace it.
                    else -> existingOrNewChat(botUserId)
                }
            }
            is BridgeResult.Failure -> {
                val known = network.managementRoomId
                if (known != null && enter(known)) known else existingOrNewChat(botUserId)
            }
        }
    }

    /** True when the user is in the room, joining it first when the bridge made it and only invited the user. */
    private suspend fun enter(roomId: RoomId): Boolean {
        val membership = matrixClient.getRoomInfo(roomId).getOrNull()?.currentUserMembership
        return membership == CurrentUserMembership.JOINED || matrixClient.joinRoom(roomId).isSuccess
    }

    private suspend fun existingOrNewChat(botUserId: UserId): RoomId? {
        val existing = matrixClient.findDM(botUserId).getOrElse {
            Timber.tag(TAG).w("could not look for the chat with a bridge bot")
            return null
        }
        return existing ?: newChat(botUserId)
    }

    private suspend fun newChat(botUserId: UserId): RoomId? {
        // Not encrypted: a bridge without end-to-bridge encryption could not read an encrypted chat.
        val roomId = matrixClient.createDM(botUserId, isEncrypted = false).getOrNull()
        if (roomId == null) {
            Timber.tag(TAG).w("could not start a chat with a bridge bot")
        } else {
            // The bridge now has a management room: the registry learns it, and the inbox keeps it out of the list.
            backend.requestRefresh()
        }
        return roomId
    }
}
