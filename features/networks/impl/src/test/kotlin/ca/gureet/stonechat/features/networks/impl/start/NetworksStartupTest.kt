/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.start

import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.registry.LeftRoomMemory
import ca.gureet.stonechat.features.networks.impl.registry.room
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NetworksStartupTest {
    private val done = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1)
    private val pending = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1, spacesPending = 1)
    private val waitingForSpace = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1, loginsWithoutSpace = 1)

    private val leftEvents = MutableSharedFlow<RoomId>()
    private val leftRooms = LeftRoomMemory(file = null)
    private val isInForeground = MutableStateFlow(false)

    private fun TestScope.aStartup(registry: FakeBridgeRegistry) = NetworksStartup(
        registry = registry,
        leftRooms = leftRooms,
        leftRoomEvents = leftEvents,
        isInForeground = isInForeground,
        scope = backgroundScope,
        nowMs = { testScheduler.currentTime },
        config = StartupConfig(retryDelaysMs = listOf(100, 200, 300), newChatsDebounceMs = 50, askAgainAfterMs = 100_000),
    )

    @Test
    fun `start refreshes once, and starting again does nothing`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { done })
        val startup = aStartup(registry)
        startup.start()
        startup.start()
        runCurrent()
        advanceTimeBy(10_000)
        assertThat(registry.refreshCount).isEqualTo(1)
        assertThat(registry.membershipRefreshCount).isEqualTo(0)
    }

    @Test
    fun `while work is left, membership passes follow with pauses, up to the cap`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { pending })
        aStartup(registry).start()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(1)
        advanceTimeBy(101)
        assertThat(registry.membershipRefreshCount).isEqualTo(1)
        advanceTimeBy(10_000)
        assertThat(registry.membershipRefreshCount).isEqualTo(3)
        assertThat(registry.refreshCount).isEqualTo(1)
    }

    @Test
    fun `chats of a big community that never arrive stop the retries at the cap`() = runTest {
        // M7: a community lists sub-groups the user is not in; they stay "waiting for invite" for good.
        val registry = FakeBridgeRegistry(refreshResult = { done.copy(chatsWaitingForInvite = 5_000) })
        aStartup(registry).start()
        advanceTimeBy(60_000)
        assertThat(registry.refreshCount).isEqualTo(1)
        assertThat(registry.membershipRefreshCount).isEqualTo(3)
    }

    @Test
    fun `a login still without its space gets full refreshes`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { waitingForSpace })
        aStartup(registry).start()
        advanceTimeBy(10_000)
        assertThat(registry.refreshCount).isEqualTo(4)
        assertThat(registry.membershipRefreshCount).isEqualTo(0)
    }

    @Test
    fun `a room the user leaves is remembered`() = runTest {
        aStartup(FakeBridgeRegistry(refreshResult = { done })).start()
        runCurrent()
        leftEvents.emit(room(1))
        runCurrent()
        assertThat(leftRooms.isLeft(room(1))).isTrue()
    }

    @Test
    fun `new bridge chats lead to a membership pass, after a quiet moment`() = runTest {
        val registry = FakeBridgeRegistry(bridgeRoomIds = setOf(room(1)), refreshResult = { done })
        aStartup(registry).start()
        runCurrent()
        assertThat(registry.membershipRefreshCount).isEqualTo(0)
        registry.bridgeRoomIds.value = setOf(room(1), room(2))
        runCurrent()
        registry.bridgeRoomIds.value = setOf(room(1), room(2), room(3))
        runCurrent()
        advanceTimeBy(51)
        assertThat(registry.membershipRefreshCount).isEqualTo(1)
    }

    @Test
    fun `A02-3 - a bridge that did not answer, and a server that could not be asked, are asked again`() = runTest {
        val notAnswered = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1, bridgesNotAnswered = 1)
        for (result in listOf(notAnswered, RefreshResult(discovery = DiscoveryOutcome.COULD_NOT_ASK))) {
            var calls = 0
            val registry = FakeBridgeRegistry(refreshResult = { if (++calls <= 2) result else done })
            aStartup(registry).start()
            advanceTimeBy(10_000)
            assertThat(registry.refreshCount).isEqualTo(3)
            assertThat(registry.membershipRefreshCount).isEqualTo(0)
        }
    }

    @Test
    fun `A02-1 - the bridges are asked again when the app comes back, not more often than the interval`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { done })
        aStartup(registry).start()
        advanceTimeBy(1_000_000)
        assertThat(registry.refreshCount).isEqualTo(1)

        isInForeground.value = true
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
        // Away and back at once, a few times.
        repeat(5) {
            isInForeground.value = false
            advanceTimeBy(1_000)
            isInForeground.value = true
            advanceTimeBy(1_000)
        }
        assertThat(registry.refreshCount).isEqualTo(2)
        // An app that stays open asks too.
        advanceTimeBy(100_000)
        assertThat(registry.refreshCount).isEqualTo(3)
        advanceTimeBy(100_000)
        assertThat(registry.refreshCount).isEqualTo(4)
    }

    @Test
    fun `A02-1 - asking again does not repeat retries that ran out on the same thing`() = runTest {
        var result = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 2, bridgesNotAnswered = 1)
        val registry = FakeBridgeRegistry(refreshResult = { result })
        isInForeground.value = true
        aStartup(registry).start()
        advanceTimeBy(10_000)
        // The first refresh and its three retries.
        assertThat(registry.refreshCount).isEqualTo(4)
        advanceTimeBy(100_000)
        assertThat(registry.refreshCount).isEqualTo(5)
        // Something else is missing now: that gets its retries.
        result = result.copy(bridgesNotAnswered = 2)
        advanceTimeBy(100_000)
        assertThat(registry.refreshCount).isEqualTo(9)
    }

    @Test
    fun `a refresh request runs a full refresh`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { done })
        val startup = aStartup(registry)
        startup.start()
        runCurrent()
        startup.requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
    }

    @Test
    fun `a refresh request while a refresh is still running asks the registry again`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val registry = FakeBridgeRegistry(
            refreshResult = {
                if (calls++ == 0) gate.await()
                done
            }
        )
        val startup = aStartup(registry)
        startup.start()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(1)
        // A login completes while the first refresh is still running: the registry is asked again (and itself runs a new
        // pass rather than handing back the running one; see DefaultBridgeRegistryTest).
        startup.requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
    }

    @Test
    fun `a cancelled refresh ends the retries`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { pending.copy(cancelled = true) })
        aStartup(registry).start()
        runCurrent()
        advanceTimeBy(10_000)
        assertThat(registry.refreshCount).isEqualTo(1)
        assertThat(registry.membershipRefreshCount).isEqualTo(0)
    }

    @Test
    fun `a refresh request before start starts`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { done })
        aStartup(registry).requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(1)
    }

    @Test
    fun `a failing registry does not stop the loops`() = runTest {
        var calls = 0
        val registry = FakeBridgeRegistry(refreshResult = { if (calls++ == 0) error("boom") else done })
        val startup = aStartup(registry)
        startup.start()
        runCurrent()
        startup.requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
    }

    @Test
    fun `a refresh request during the first refresh's retries is not lost`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { pending })
        val startup = aStartup(registry)
        startup.start()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(1)
        startup.requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
    }
}
