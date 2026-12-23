/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.botchat

import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.di.FakeNetworksBackend
import ca.gureet.stonechat.features.networks.impl.registry.A_BRIDGE_URL
import ca.gureet.stonechat.features.networks.impl.registry.aWhoami
import ca.gureet.stonechat.features.networks.impl.registry.toNetwork
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aRoomInfo
import kotlinx.coroutines.test.runTest
import org.junit.Test

private val BOT = UserId("@whatsappbot:example.org")
private val MANAGEMENT = RoomId("!management:example.org")
private val EXISTING = RoomId("!existing:example.org")
private val CREATED = RoomId("!created:example.org")

class BotChatOpenerTest {
    private val created = mutableListOf<Pair<UserId, Boolean>>()
    private val joins = mutableListOf<RoomId>()

    /** What the client knows about each room. A room not listed is unknown to it, and cannot be joined. */
    private val memberships = mutableMapOf<RoomId, CurrentUserMembership>()

    private val client = FakeMatrixClient().apply {
        getRoomInfoLambda = { roomId -> Result.success(memberships[roomId]?.let { aRoomInfo(id = roomId, currentUserMembership = it) }) }
        joinRoomLambda = { roomId ->
            joins += roomId
            if (memberships[roomId] == CurrentUserMembership.INVITED) Result.success(null) else Result.failure(IllegalStateException("not invited"))
        }
        createDmResult = { userId, isEncrypted ->
            created += userId to isEncrypted
            Result.success(CREATED)
        }
        givenFindDmResult(Result.success(null))
    }

    private fun backend(savedManagementRoom: RoomId? = null) = FakeNetworksBackend(
        listOf(aWhoami(managementRoom = savedManagementRoom?.value).toNetwork(A_BRIDGE_URL)),
    )

    private fun FakeNetworksBackend.bridgeSays(managementRoom: RoomId?) {
        whoamiResult = { BridgeResult.Success(aWhoami(managementRoom = managementRoom?.value)) }
    }

    private suspend fun FakeNetworksBackend.open() = DefaultBotChatOpener(this, client).open(A_BRIDGE_URL)

    @Test
    fun `the management room the bridge names is opened, over another chat with the bot`() = runTest {
        memberships[MANAGEMENT] = CurrentUserMembership.JOINED
        client.givenFindDmResult(Result.success(EXISTING))
        val backend = backend().apply { bridgeSays(MANAGEMENT) }
        assertThat(backend.open()).isEqualTo(MANAGEMENT)
        assertThat(joins).isEmpty()
        assertThat(created).isEmpty()
        assertThat(backend.refreshCount).isEqualTo(0)
    }

    @Test
    fun `a management room the user is only invited to is joined`() = runTest {
        memberships[MANAGEMENT] = CurrentUserMembership.INVITED
        val backend = backend().apply { bridgeSays(MANAGEMENT) }
        assertThat(backend.open()).isEqualTo(MANAGEMENT)
        assertThat(joins).containsExactly(MANAGEMENT)
        assertThat(created).isEmpty()
    }

    @Test
    fun `without a management room a new unencrypted chat is made, and the registry asked to look again`() = runTest {
        // An older chat with the bot takes no command without the prefix, so it is not reused.
        client.givenFindDmResult(Result.success(EXISTING))
        val backend = backend().apply { bridgeSays(null) }
        assertThat(backend.open()).isEqualTo(CREATED)
        assertThat(created).containsExactly(BOT to false)
        assertThat(backend.requestRefreshCount).isEqualTo(1)
    }

    @Test
    fun `a saved management room the bridge no longer names is not opened`() = runTest {
        memberships[MANAGEMENT] = CurrentUserMembership.JOINED
        val backend = backend(savedManagementRoom = MANAGEMENT).apply { bridgeSays(null) }
        assertThat(backend.open()).isEqualTo(CREATED)
    }

    @Test
    fun `a management room that cannot be entered falls back to the chat there is`() = runTest {
        memberships[MANAGEMENT] = CurrentUserMembership.LEFT
        client.givenFindDmResult(Result.success(EXISTING))
        val backend = backend().apply { bridgeSays(MANAGEMENT) }
        assertThat(backend.open()).isEqualTo(EXISTING)
        assertThat(created).isEmpty()
    }

    @Test
    fun `a bridge that does not answer opens the saved management room`() = runTest {
        memberships[MANAGEMENT] = CurrentUserMembership.JOINED
        val backend = backend(savedManagementRoom = MANAGEMENT)
        assertThat(backend.open()).isEqualTo(MANAGEMENT)
        assertThat(created).isEmpty()
    }

    @Test
    fun `a bridge that does not answer, with nothing saved, opens the chat there is or makes one`() = runTest {
        client.givenFindDmResult(Result.success(EXISTING))
        assertThat(backend().open()).isEqualTo(EXISTING)
        assertThat(created).isEmpty()
        client.givenFindDmResult(Result.success(null))
        assertThat(backend().open()).isEqualTo(CREATED)
    }

    @Test
    fun `a failed search for the chat makes none`() = runTest {
        client.givenFindDmResult(Result.failure(IllegalStateException("no store")))
        assertThat(backend().open()).isNull()
        assertThat(created).isEmpty()
    }

    @Test
    fun `a chat that cannot be made gives nothing`() = runTest {
        client.givenCreateDmResult(Result.failure(IllegalStateException("offline")))
        val backend = backend().apply { bridgeSays(null) }
        assertThat(backend.open()).isNull()
        assertThat(backend.requestRefreshCount).isEqualTo(0)
    }

    @Test
    fun `a bridge the session may not call yet is looked up first`() = runTest {
        val backend = backend().apply {
            isListedResult = { false }
            bridgeSays(null)
        }
        assertThat(backend.open()).isEqualTo(CREATED)
        assertThat(backend.refreshCount).isEqualTo(1)
    }

    @Test
    fun `a bridge without a bot, or not on the list, has no chat`() = runTest {
        val noBot = FakeNetworksBackend(listOf(aWhoami(bot = null).toNetwork(A_BRIDGE_URL)))
        assertThat(noBot.open()).isNull()
        assertThat(FakeNetworksBackend().open()).isNull()
        assertThat(created).isEmpty()
    }
}
