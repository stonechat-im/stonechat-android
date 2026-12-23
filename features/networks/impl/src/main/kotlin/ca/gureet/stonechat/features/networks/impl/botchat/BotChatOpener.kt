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
 *
 * The chat is encrypted when the bot can read it: a new one is made encrypted, and an older one has encryption turned
 * on. A bot without device keys gets an unencrypted chat, since it could not read any other.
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
                    enter(managementRoomId) -> encrypted(managementRoomId, botUserId)
                    // The bridge still counts a room the user can no longer enter: a new one would not replace it.
                    else -> existingOrNewChat(botUserId)
                }
            }
            is BridgeResult.Failure -> {
                val known = network.managementRoomId
                if (known != null && enter(known)) encrypted(known, botUserId) else existingOrNewChat(botUserId)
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
        return if (existing != null) encrypted(existing, botUserId) else newChat(botUserId)
    }

    /**
     * Turns encryption on in a chat that has none, when the bot can read it. It cannot be turned off again. Gives back
     * [roomId]: a chat where this is not allowed, or fails, is opened as it is.
     */
    private suspend fun encrypted(roomId: RoomId, botUserId: UserId): RoomId {
        if (matrixClient.getRoomInfo(roomId).getOrNull()?.isEncrypted != false) return roomId
        if (backend.hasDeviceKeys(botUserId) != true) return roomId
        matrixClient.getJoinedRoom(roomId)?.use { room ->
            room.enableEncryption().onFailure { Timber.tag(TAG).w("could not encrypt the chat with a bridge bot") }
        }
        return roomId
    }

    private suspend fun newChat(botUserId: UserId): RoomId? {
        // Guessing wrong would leave the chat unencrypted, or unreadable to the bot: without an answer, no chat is made.
        val encrypt = backend.hasDeviceKeys(botUserId)
        if (encrypt == null) {
            Timber.tag(TAG).w("could not tell whether a bridge bot can read an encrypted chat")
            return null
        }
        val roomId = matrixClient.createDM(botUserId, isEncrypted = encrypt).getOrNull()
        if (roomId == null) {
            Timber.tag(TAG).w("could not start a chat with a bridge bot")
        } else {
            // The bridge now has a management room: the registry learns it, and the inbox keeps it out of the list.
            backend.requestRefresh()
        }
        return roomId
    }
}
