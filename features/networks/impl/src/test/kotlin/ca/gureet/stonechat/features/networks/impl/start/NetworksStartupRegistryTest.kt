/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.start

import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import ca.gureet.stonechat.features.networks.impl.registry.ANOTHER_BRIDGE_URL
import ca.gureet.stonechat.features.networks.impl.registry.ANOTHER_SPACE_ID
import ca.gureet.stonechat.features.networks.impl.registry.A_BOT_USER_ID
import ca.gureet.stonechat.features.networks.impl.registry.A_BRIDGE_URL
import ca.gureet.stonechat.features.networks.impl.registry.A_SPACE_ID
import ca.gureet.stonechat.features.networks.impl.registry.DefaultBridgeRegistry
import ca.gureet.stonechat.features.networks.impl.registry.FakeBridgeDirectory
import ca.gureet.stonechat.features.networks.impl.registry.FakeBridgeRoomGateway
import ca.gureet.stonechat.features.networks.impl.registry.LeftRoomMemory
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import ca.gureet.stonechat.features.networks.impl.registry.SpaceRooms
import ca.gureet.stonechat.features.networks.impl.registry.aLogin
import ca.gureet.stonechat.features.networks.impl.registry.aWhoami
import ca.gureet.stonechat.features.networks.impl.registry.room
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Audit A02, findings 3 and 4: the start-up loop with the real registry, over days in which the app is only running. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworksStartupRegistryTest {
    private val directory = FakeBridgeDirectory()
    private val gateway = FakeBridgeRoomGateway()
    private val community = RoomId("!community:example.org")
    private val signal = BridgeResult.Success(
        aWhoami(networkId = "signal", name = "Signal", bot = "@signalbot:example.org", logins = listOf(aLogin("s", ANOTHER_SPACE_ID)))
    )

    private fun TestScope.start() = DefaultBridgeRegistry(directory, gateway, store = null, scope = backgroundScope).also { registry ->
        NetworksStartup(
            registry = registry,
            leftRooms = LeftRoomMemory(file = null),
            leftRoomEvents = emptyFlow(),
            // In the background, so that nothing here is the work of the foreground's "ask again".
            isInForeground = flowOf(false),
            scope = backgroundScope,
            nowMs = { testScheduler.currentTime },
        ).start()
    }

    private fun joined(rooms: List<RoomId>) = rooms.forEach { gateway.memberships[it] = RoomMembership.JOINED }

    private fun invited(room: RoomId, by: UserId = A_BOT_USER_ID) {
        gateway.memberships[room] = RoomMembership.INVITED
        gateway.inviters[room] = by
    }

    private fun madeByBot(space: RoomId, chats: List<RoomId>) {
        gateway.spaces += space
        gateway.notSpaces += chats
        (chats + space).forEach { gateway.creatorsOf[it] = setOf(A_BOT_USER_ID) }
    }

    @Test
    fun `a chat of a bridge that was down when the app started is accepted, once the bridge is back`() = runTest {
        directory.discoverResult = DiscoveryResult.Found(listOf(A_BRIDGE_URL, ANOTHER_BRIDGE_URL))
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        directory.whoamiResults[ANOTHER_BRIDGE_URL] = BridgeResult.Failure(BridgeError.TimedOut)
        joined(listOf(A_SPACE_ID, ANOTHER_SPACE_ID))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, emptyList()), SpaceRooms(ANOTHER_SPACE_ID, listOf(room(1)))))
        invited(room(1), by = UserId("@signalbot:example.org"))
        start()
        advanceTimeBy(20_000)
        assertThat(gateway.joinCalls).isEmpty()

        directory.whoamiResults[ANOTHER_BRIDGE_URL] = signal
        advanceTimeBy(60_000)
        assertThat(gateway.joinCalls).containsExactly(room(1))
    }

    @Test
    fun `a bridge that comes back after the retries ran out is asked when a chat appears`() = runTest {
        directory.discoverResult = DiscoveryResult.Found(listOf(A_BRIDGE_URL, ANOTHER_BRIDGE_URL))
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        directory.whoamiResults[ANOTHER_BRIDGE_URL] = signal
        joined(listOf(A_SPACE_ID, ANOTHER_SPACE_ID))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, emptyList()), SpaceRooms(ANOTHER_SPACE_ID, emptyList())))
        val registry = start()
        // It answered at first, so its login and space are known, then it went down.
        advanceTimeBy(60_000)
        directory.whoamiResults[ANOTHER_BRIDGE_URL] = BridgeResult.Failure(BridgeError.Unreachable)
        registry.refresh()
        advanceTimeBy(24 * HOUR_MS)

        directory.whoamiResults[ANOTHER_BRIDGE_URL] = signal
        invited(room(1), by = UserId("@signalbot:example.org"))
        gateway.filters.emit(listOf(SpaceRooms(ANOTHER_SPACE_ID, listOf(room(1)))))
        advanceTimeBy(60_000)
        assertThat(gateway.joinCalls).containsExactly(room(1))
    }

    @Test
    fun `a new chat in a community is accepted`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community, room(1)))
        madeByBot(community, listOf(room(1), room(2)))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(room(1)))))
        start()
        advanceTimeBy(HOUR_MS)
        assertThat(gateway.joinCalls).isEmpty()

        invited(room(2))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(room(1), room(2)))))
        advanceTimeBy(60_000)
        assertThat(gateway.joinCalls).containsExactly(room(2))
    }

    @Test
    fun `a new community is joined, then its chats`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, emptyList())))
        start()
        advanceTimeBy(HOUR_MS)

        madeByBot(community, listOf(room(1)))
        invited(community)
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community))))
        advanceTimeBy(HOUR_MS)
        assertThat(gateway.joinCalls).containsExactly(community)

        // The SDK lists the community's rooms once the user is in it.
        invited(room(1))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(room(1)))))
        advanceTimeBy(60_000)
        assertThat(gateway.joinCalls).containsExactly(community, room(1)).inOrder()
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}
