/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import app.cash.turbine.TurbineTestContext
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.ChatCapabilities
import ca.gureet.stonechat.features.networks.test.aNetwork
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.tests.testutils.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val WHATSAPP = "https://bridges.example.org/whatsapp"
private const val INSTAGRAM = "https://bridges.example.org/instagram"

private val SEARCH_ONLY = BridgeResult.Success(ChatCapabilities(createDm = true, search = true))

/** Skips states until one matches. */
private suspend fun TurbineTestContext<NewChatState>.awaitState(predicate: (NewChatState) -> Boolean): NewChatState {
    while (true) {
        val state = awaitItem()
        if (predicate(state)) return state
    }
}

private fun NewChatState.titles() = (people as? People.Found)?.rows?.map { it.title }.orEmpty()

private fun NewChatState.failure() = (startAction as? AsyncAction.Failure)?.error as? NewChatException

class NewChatPresenterTest {
    private val whatsApp = aNetwork(bridgeUrl = WHATSAPP)
    private val instagram = aNetwork(bridgeUrl = INSTAGRAM, networkId = "instagram", name = "Instagram")

    private fun aBackend() = FakeNewChatBackend(listOf(whatsApp, instagram)).apply {
        chatApi.capabilities[INSTAGRAM] = SEARCH_ONLY
        chatApi.contactsResult = BridgeResult.Success(listOf(aBridgeUser(id = "15550101", name = "Bo"), aBridgeUser(id = "15550102", name = "Al")))
    }

    @Test
    fun `the first account's contacts are listed by name and filtered as the user types`() = runTest {
        val backend = aBackend()
        NewChatScreenPresenter(backend).test {
            val listed = awaitState { it.people is People.Found }
            assertThat(listed.accounts.map { it.networkName }).containsExactly("WhatsApp", "Instagram").inOrder()
            assertThat(listed.selected?.networkName).isEqualTo("WhatsApp")
            assertThat(listed.hint).isEqualTo(SearchHint.NAME_OR_NUMBER)
            assertThat(listed.titles()).containsExactly("Al", "Bo").inOrder()

            listed.queryState.setTextAndPlaceCursorAtEnd("bo")
            val filtered = awaitState { it.titles() == listOf("Bo") }

            filtered.eventSink(NewChatEvent.ClearQuery)
            awaitState { it.titles().size == 2 }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.listed).containsExactly(WHATSAPP, INSTAGRAM)
    }

    @Test
    fun `a bridge that cannot start chats is left out, and with none left the screen gives way`() = runTest {
        val backend = aBackend()
        backend.chatApi.capabilities[INSTAGRAM] = BridgeResult.Success(ChatCapabilities())
        backend.chatApi.capabilities[WHATSAPP] = BridgeResult.Failure(BridgeError.NotSupported)
        NewChatScreenPresenter(backend).test {
            val state = awaitState { it.nothingToOffer }
            assertThat(state.accounts).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a new number gets a chat row, and one without its country code a hint`() = runTest {
        val backend = aBackend()
        NewChatScreenPresenter(backend).test {
            val listed = awaitState { it.people is People.Found }

            listed.queryState.setTextAndPlaceCursorAtEnd("+44 7700 900188")
            val typed = awaitState { it.suggestion is Suggestion.Chat }
            assertThat(typed.suggestion).isEqualTo(Suggestion.Chat(TypedTarget.Phone("+447700900188")))
            assertThat(typed.people).isEqualTo(People.Nobody(NobodyReason.ONLY_SUGGESTION))

            typed.queryState.setTextAndPlaceCursorAtEnd("07700 900188")
            awaitState { it.suggestion == Suggestion.NeedsCountryCode }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a network with search is asked once there are two characters`() = runTest {
        val backend = aBackend()
        backend.chatApi.searchResult = BridgeResult.Success(listOf(aBridgeUser(id = "15550103", name = "Amir")))
        NewChatScreenPresenter(backend).test {
            val listed = awaitState { it.people is People.Found }
            listed.eventSink(NewChatEvent.SelectAccount(listed.accounts[1].key))
            val instagramState = awaitState { it.people == People.Nobody(NobodyReason.TYPE_TO_SEARCH) }
            assertThat(instagramState.hint).isEqualTo(SearchHint.NAME_OR_USERNAME)

            instagramState.queryState.setTextAndPlaceCursorAtEnd("am")
            val found = awaitState { it.people is People.Found }
            assertThat(found.titles()).containsExactly("Amir")
            assertThat((found.people as People.Found).source).isEqualTo(PeopleSource.SEARCH)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.chatApi.searches).containsExactly("am")
    }

    @Test
    fun `tapping a number creates the chat, joins it and gives the room`() = runTest {
        val backend = aBackend()
        NewChatScreenPresenter(backend).test {
            val listed = awaitState { it.people is People.Found }
            listed.eventSink(NewChatEvent.Start("+447700900188", "+447700900188"))
            val done = awaitState { it.startAction is AsyncAction.Success }
            assertThat((done.startAction as AsyncAction.Success).data).isEqualTo(A_DM_ROOM)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.chatApi.created).containsExactly("login-1" to "+447700900188")
        assertThat(backend.entered).containsExactly(A_DM_ROOM)
    }

    @Test
    fun `a number that is not on the network says so, and taps while working do nothing`() = runTest {
        val backend = aBackend()
        backend.chatApi.createResult = BridgeResult.Failure(BridgeError.NotFound("not on the network"))
        val gate = CompletableDeferred<Unit>()
        backend.chatApi.createGate = gate
        NewChatScreenPresenter(backend).test {
            val listed = awaitState { it.people is People.Found }
            listed.eventSink(NewChatEvent.Start("+447700900188", "+447700900188"))
            val working = awaitState { it.startAction is AsyncAction.Loading }
            working.eventSink(NewChatEvent.Start("15550101", "Bo"))
            gate.complete(Unit)
            val failed = awaitState { it.startAction is AsyncAction.Failure }
            assertThat(failed.failure()?.failure).isEqualTo(NewChatFailure.NotOnNetwork)
            assertThat(failed.failure()?.who).isEqualTo("+447700900188")

            failed.eventSink(NewChatEvent.DismissError)
            awaitState { it.startAction is AsyncAction.Uninitialized }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.chatApi.created).hasSize(1)
        assertThat(backend.entered).isEmpty()
    }

    @Test
    fun `cancelling ends the wait for the bridge, and another chat can be started`() = runTest {
        val backend = aBackend()
        backend.chatApi.createGate = CompletableDeferred()
        NewChatScreenPresenter(backend).test {
            val listed = awaitState { it.people is People.Found }
            listed.eventSink(NewChatEvent.Start("15550101", "Bo"))
            val working = awaitState { it.startAction is AsyncAction.Loading }
            working.eventSink(NewChatEvent.CancelStart)
            val cancelled = awaitState { it.startAction is AsyncAction.Uninitialized }
            assertThat(backend.chatApi.cancelled).isEqualTo(1)
            assertThat(cancelled.titles()).containsExactly("Al", "Bo").inOrder()

            backend.chatApi.createGate = null
            cancelled.eventSink(NewChatEvent.Start("15550102", "Al"))
            awaitState { it.startAction is AsyncAction.Success }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.chatApi.created.map { it.second }).containsExactly("15550101", "15550102").inOrder()
        assertThat(backend.entered).containsExactly(A_DM_ROOM)
    }

    @Test
    fun `cancelling just as the chat is there does not take it back`() = runTest {
        val backend = aBackend()
        NewChatScreenPresenter(backend).test {
            val listed = awaitState { it.people is People.Found }
            listed.eventSink(NewChatEvent.Start("15550101", "Bo"))
            val done = awaitState { it.startAction is AsyncAction.Success }
            done.eventSink(NewChatEvent.CancelStart)
            // Any later state shows it.
            done.eventSink(NewChatEvent.SelectAccount(done.accounts[1].key))
            val later = awaitState { it.selectedKey == done.accounts[1].key }
            assertThat(later.startAction).isEqualTo(done.startAction)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a chat that cannot be joined says it was made`() = runTest {
        val backend = aBackend()
        backend.canEnter = false
        NewChatScreenPresenter(backend).test {
            val listed = awaitState { it.people is People.Found }
            listed.eventSink(NewChatEvent.Start("15550101", "Bo"))
            val failed = awaitState { it.startAction is AsyncAction.Failure }
            assertThat(failed.failure()?.failure).isEqualTo(NewChatFailure.CreatedNotOpened)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a bridge that could not be reached is asked again on retry`() = runTest {
        val backend = aBackend()
        backend.chatApi.capabilities[WHATSAPP] = BridgeResult.Failure(BridgeError.Unreachable)
        NewChatScreenPresenter(backend).test {
            val failed = awaitState { it.people is People.Failed }
            assertThat(failed.people).isEqualTo(People.Failed(NewChatFailure.Unreachable))

            backend.chatApi.capabilities.remove(WHATSAPP)
            failed.eventSink(NewChatEvent.Retry)
            val listed = awaitState { it.people is People.Found }
            assertThat(listed.titles()).containsExactly("Al", "Bo").inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
