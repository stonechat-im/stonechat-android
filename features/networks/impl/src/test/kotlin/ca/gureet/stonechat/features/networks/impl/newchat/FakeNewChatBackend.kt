/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.impl.client.BridgeChatApi
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.BridgeUser
import ca.gureet.stonechat.features.networks.impl.client.ChatCapabilities
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

internal val A_DM_ROOM = RoomId("!dm:example.org")

internal fun aBridgeUser(id: String = "15550100", name: String? = "Test Person", dmRoomId: RoomId? = null) =
    BridgeUser(id = id, name = name, avatarMxcUrl = null, identifiers = listOf("tel:+$id"), ghostUserId = null, dmRoomId = dmRoomId)

internal class FakeBridgeChatApi : BridgeChatApi {
    /** By bridge URL. A bridge not listed has every capability a phone network has. */
    val capabilities = mutableMapOf<String, BridgeResult<ChatCapabilities>>()
    var contactsResult: BridgeResult<List<BridgeUser>> = BridgeResult.Success(emptyList())
    var searchResult: BridgeResult<List<BridgeUser>> = BridgeResult.Success(emptyList())
    var createResult: BridgeResult<BridgeUser> = BridgeResult.Success(aBridgeUser(dmRoomId = A_DM_ROOM))
    var createGate: CompletableDeferred<Unit>? = null

    val searches = mutableListOf<String>()

    /** Login ID and identifier of every [createDm]. */
    val created = mutableListOf<Pair<String, String>>()

    /** How many calls of [createDm] were given up while they waited. */
    var cancelled = 0
        private set

    override suspend fun chatCapabilities(bridgeUrl: String): BridgeResult<ChatCapabilities> =
        capabilities[bridgeUrl] ?: BridgeResult.Success(ChatCapabilities(createDm = true, lookupPhone = true, contactList = true))

    override suspend fun contacts(bridgeUrl: String, loginId: String) = contactsResult

    override suspend fun searchUsers(bridgeUrl: String, loginId: String, query: String): BridgeResult<List<BridgeUser>> {
        searches += query
        return searchResult
    }

    override suspend fun createDm(bridgeUrl: String, loginId: String, identifier: String): BridgeResult<BridgeUser> {
        created += loginId to identifier
        try {
            createGate?.await()
        } catch (e: CancellationException) {
            cancelled++
            throw e
        }
        return createResult
    }
}

internal class FakeNewChatBackend(networks: List<Network>) : NewChatBackend {
    override val networks = MutableStateFlow(networks)
    override val chatApi = FakeBridgeChatApi()
    var canEnter = true
    val listed = mutableListOf<String>()
    val entered = mutableListOf<RoomId>()

    override suspend fun ensureListed(bridgeUrl: String) {
        listed += bridgeUrl
    }

    override suspend fun enterRoom(roomId: RoomId): Boolean {
        entered += roomId
        return canEnter
    }
}
