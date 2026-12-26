/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

import app.cash.turbine.TurbineTestContext
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.botchat.BotChatOpener
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.di.FakeNetworksBackend
import ca.gureet.stonechat.features.networks.impl.manual.AddBridgeResult
import ca.gureet.stonechat.features.networks.impl.manual.MAX_MANUAL_BRIDGES
import ca.gureet.stonechat.features.networks.test.aNetwork
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.tests.testutils.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val WHATSAPP = "https://bridges.example.org/whatsapp"
private const val TELEGRAM = "https://bridges.example.org/telegram"

/** Skips states until one matches. */
private suspend fun TurbineTestContext<NetworksListState>.awaitState(predicate: (NetworksListState) -> Boolean): NetworksListState {
    while (true) {
        val state = awaitItem()
        if (predicate(state)) return state
    }
}

private fun presenter(
    backend: FakeNetworksBackend,
    botChats: BotChatOpener = BotChatOpener { null },
) = NetworksScreenPresenter(backend, botChats)

@OptIn(ExperimentalCoroutinesApi::class)
class NetworksListPresenterTest {
    private val connected = aNetwork(bridgeUrl = WHATSAPP)
    private val available = aNetwork(bridgeUrl = TELEGRAM, networkId = "telegram", name = "Telegram", logins = emptyList())

    @Test
    fun `opening the screen refreshes once and shows the groups`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected, available))
        presenter(backend).test {
            val state = awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            assertThat(state.connected.map { it.networkName }).containsExactly("WhatsApp")
            assertThat(state.available.map { it.networkName }).containsExactly("Telegram")
            assertThat(state.needsAttention).isEmpty()
            assertThat(state.emptyReason).isNull()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.refreshCount).isEqualTo(1)
    }

    @Test
    fun `with no networks, the empty reason follows the refresh`() = runTest {
        val backend = FakeNetworksBackend()
        backend.refreshGate = CompletableDeferred()
        backend.refreshResult = RefreshResult(discovery = DiscoveryOutcome.COULD_NOT_ASK)
        presenter(backend).test {
            assertThat(awaitItem().emptyReason).isEqualTo(EmptyReason.LOADING)
            backend.refreshGate?.complete(Unit)
            val couldNotAsk = awaitState { it.emptyReason == EmptyReason.COULD_NOT_ASK }
            backend.refreshResult = RefreshResult(discovery = DiscoveryOutcome.NONE_PUBLISHED)
            couldNotAsk.eventSink(NetworksListEvent.Refresh)
            awaitState { it.emptyReason == EmptyReason.NONE_PUBLISHED }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a refresh that leaves work asks the session to carry on`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected))
        backend.refreshResult = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1, spacesPending = 1)
        presenter(backend).test {
            awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.requestRefreshCount).isEqualTo(1)
    }

    @Test
    fun `overlapping refreshes keep the spinner until the last one ends`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected))
        val first = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        backend.refreshGates += first
        backend.refreshGates += second
        presenter(backend).test {
            val opened = awaitState { it.isRefreshing }
            val row = opened.connected.single()
            opened.eventSink(NetworksListEvent.AskDisconnect(row))
            awaitState { it.dialog is NetworksDialog.ConfirmDisconnect }.eventSink(NetworksListEvent.Disconnect(row))
            awaitState { it.dialog == null }
            runCurrent()
            assertThat(backend.refreshCount).isEqualTo(2)
            first.complete(Unit)
            runCurrent()
            assertThat(expectMostRecentItem().isRefreshing).isTrue()
            second.complete(Unit)
            awaitState { !it.isRefreshing }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `disconnecting logs out of the login after the confirmation, and a failure is shown`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected))
        backend.loginApi.logoutResult = BridgeResult.Failure(BridgeError.Unreachable)
        presenter(backend).test {
            val state = awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            val row = state.connected.single()
            // Without the confirmation dialog, nothing happens.
            state.eventSink(NetworksListEvent.Disconnect(row))
            runCurrent()
            assertThat(backend.loginApi.logoutCalls).isEmpty()
            state.eventSink(NetworksListEvent.AskDisconnect(row))
            val asking = awaitState { it.dialog is NetworksDialog.ConfirmDisconnect }
            asking.eventSink(NetworksListEvent.Disconnect(row))
            // A second tap finds the dialog gone.
            asking.eventSink(NetworksListEvent.Disconnect(row))
            awaitState { it.dialog == NetworksDialog.Error(NetworksError.DISCONNECT_FAILED) }
            runCurrent()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.logoutCalls).containsExactly("login-1")
        assertThat(backend.refreshCount).isEqualTo(2)
    }

    @Test
    fun `an http address is refused before any confirmation`() = runTest {
        val backend = FakeNetworksBackend()
        presenter(backend).test {
            awaitItem().eventSink(NetworksListEvent.AddBridge)
            val entering = awaitState { it.dialog is NetworksDialog.EnterBridgeAddress }
            entering.eventSink(NetworksListEvent.SubmitBridgeAddress("http://bridges.example.org/telegram"))
            awaitState { it.dialog == NetworksDialog.EnterBridgeAddress("http://bridges.example.org/telegram", AddressError.NOT_HTTPS_URL) }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.addCalls).isEmpty()
    }

    @Test
    fun `an address without a scheme is taken as https and must be confirmed`() = runTest {
        val backend = FakeNetworksBackend(isListedResult = { false })
        presenter(backend).test {
            awaitItem().eventSink(NetworksListEvent.SubmitBridgeAddress("  bridges.example.org/telegram "))
            awaitState { it.dialog == NetworksDialog.ConfirmBridgeAddress(TELEGRAM) }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.addCalls).isEmpty()
    }

    @Test
    fun `with the most manual bridges already added, a new address is refused before any confirmation`() = runTest {
        val backend = FakeNetworksBackend(isListedResult = { false })
        backend.manualBridgeUrls.value = List(MAX_MANUAL_BRIDGES) { "https://bridges.example.org/manual-$it" }
        presenter(backend).test {
            awaitItem().eventSink(NetworksListEvent.SubmitBridgeAddress(TELEGRAM))
            awaitState { it.dialog == NetworksDialog.EnterBridgeAddress(TELEGRAM, AddressError.TOO_MANY) }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.addCalls).isEmpty()
    }

    @Test
    fun `an address already on the list is refused`() = runTest {
        val backend = FakeNetworksBackend(isListedResult = { it == TELEGRAM })
        presenter(backend).test {
            awaitItem().eventSink(NetworksListEvent.SubmitBridgeAddress(TELEGRAM))
            awaitState { it.dialog == NetworksDialog.EnterBridgeAddress(TELEGRAM, AddressError.ALREADY_LISTED) }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a confirmed address is added once, then the list is refreshed`() = runTest {
        val backend = FakeNetworksBackend(isListedResult = { false })
        backend.addGate = CompletableDeferred()
        presenter(backend).test {
            val start = awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            // A confirmation the user was never shown is ignored.
            start.eventSink(NetworksListEvent.ConfirmBridgeAddress(TELEGRAM))
            start.eventSink(NetworksListEvent.SubmitBridgeAddress(TELEGRAM))
            val confirming = awaitState { it.dialog is NetworksDialog.ConfirmBridgeAddress }
            // Only the address on the dialog.
            confirming.eventSink(NetworksListEvent.ConfirmBridgeAddress("https://evil.example.net"))
            confirming.eventSink(NetworksListEvent.ConfirmBridgeAddress(TELEGRAM))
            // A double tap.
            confirming.eventSink(NetworksListEvent.ConfirmBridgeAddress(TELEGRAM))
            awaitState { it.dialog == NetworksDialog.Working }
            backend.addGate?.complete(Unit)
            awaitState { it.dialog == null }
            runCurrent()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.addCalls).containsExactly(TELEGRAM)
        assertThat(backend.refreshCount).isEqualTo(2)
    }

    @Test
    fun `a bridge for another homeserver is refused with its own message`() = runTest {
        val backend = FakeNetworksBackend(isListedResult = { false })
        backend.addResult = { AddBridgeResult.OtherHomeserver }
        presenter(backend).test {
            awaitItem().eventSink(NetworksListEvent.SubmitBridgeAddress(TELEGRAM))
            awaitState { it.dialog is NetworksDialog.ConfirmBridgeAddress }.eventSink(NetworksListEvent.ConfirmBridgeAddress(TELEGRAM))
            awaitState { it.dialog == NetworksDialog.Error(NetworksError.OTHER_HOMESERVER) }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.refreshCount).isEqualTo(1)
    }

    @Test
    fun `removing a bridge added by hand takes it off the list and refreshes`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected, available))
        backend.manualBridgeUrls.value = listOf(TELEGRAM)
        presenter(backend).test {
            val state = awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            val manualRow = state.available.single()
            assertThat(manualRow.isManual).isTrue()
            // A published bridge cannot be removed.
            state.eventSink(NetworksListEvent.RemoveBridge(state.connected.single()))
            state.eventSink(NetworksListEvent.RemoveBridge(manualRow))
            awaitState { it.available.isEmpty() }
            runCurrent()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.removeCalls).containsExactly(TELEGRAM)
        assertThat(backend.refreshCount).isEqualTo(2)
    }

    @Test
    fun `selecting a row opens its sheet, and asking to disconnect closes it`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected))
        presenter(backend).test {
            val state = awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            val row = state.connected.single()
            state.eventSink(NetworksListEvent.SelectRow(row))
            awaitState { it.selectedRow == row }.eventSink(NetworksListEvent.AskDisconnect(row))
            val asking = awaitState { it.dialog is NetworksDialog.ConfirmDisconnect }
            assertThat(asking.selectedRow).isNull()
            asking.eventSink(NetworksListEvent.CloseDialog)
            awaitState { it.dialog == null }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `messaging the bot closes the sheet, finds the chat once, and hands it to the view`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected))
        val asked = mutableListOf<String>()
        val found = CompletableDeferred<RoomId?>()
        val botChats = BotChatOpener { bridgeUrl ->
            asked += bridgeUrl
            found.await()
        }
        presenter(backend, botChats).test {
            val state = awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            val row = state.connected.single()
            assertThat(row.canMessageBot).isTrue()
            state.eventSink(NetworksListEvent.SelectRow(row))
            val sheet = awaitState { it.selectedRow == row }
            sheet.eventSink(NetworksListEvent.MessageBot(row))
            // A second tap while the chat is being found.
            sheet.eventSink(NetworksListEvent.MessageBot(row))
            val working = awaitState { it.dialog == NetworksDialog.Working }
            assertThat(working.selectedRow).isNull()
            assertThat(working.botChatToOpen).isNull()
            found.complete(RoomId("!bot:example.org"))
            val ready = awaitState { it.botChatToOpen != null && it.dialog == null }
            assertThat(ready.botChatToOpen).isEqualTo(RoomId("!bot:example.org"))
            ready.eventSink(NetworksListEvent.BotChatOpened)
            awaitState { it.botChatToOpen == null }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(asked).containsExactly(WHATSAPP)
    }

    @Test
    fun `a bot chat that cannot be opened is reported`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected))
        presenter(backend).test {
            val state = awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            state.eventSink(NetworksListEvent.MessageBot(state.connected.single()))
            val failed = awaitState { it.dialog == NetworksDialog.Error(NetworksError.BOT_CHAT_FAILED) }
            assertThat(failed.botChatToOpen).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
