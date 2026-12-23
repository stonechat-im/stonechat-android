/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Immutable
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class NewChatState(
    /** The accounts that can start a chat, or may (their bridge has not answered yet). */
    val accounts: ImmutableList<NewChatAccount>,
    val selectedKey: String?,
    val queryState: TextFieldState,
    val hint: SearchHint,
    /** The row above the list about what is typed, or null. */
    val suggestion: Suggestion?,
    val people: People,
    /** Loading while the bridge makes the chat, Success with the room to open. */
    val startAction: AsyncAction<RoomId>,
    /** No account can start a chat: the screen gives way to Element's. */
    val nothingToOffer: Boolean,
    val eventSink: (NewChatEvent) -> Unit,
) {
    val selected: NewChatAccount? get() = accounts.firstOrNull { it.key == selectedKey }
}

/** What the search field asks for, by what the bridge can look up. */
enum class SearchHint { SEARCH, NAME_OR_NUMBER, NUMBER, NAME_OR_USERNAME, USERNAME_OR_EMAIL }

@Immutable
sealed interface Suggestion {
    /** "Chat with +1…": the bridge looks it up. */
    data class Chat(val target: TypedTarget) : Suggestion

    /** A number typed without its country code. */
    data object NeedsCountryCode : Suggestion
}

@Immutable
sealed interface People {
    data object Loading : People
    data class Failed(val failure: NewChatFailure) : People
    data class Found(val source: PeopleSource, val rows: ImmutableList<PersonRow>) : People
    data class Nobody(val reason: NobodyReason) : People
}

enum class PeopleSource { CONTACTS, SEARCH }

enum class NobodyReason {
    NO_CONTACTS,
    NO_MATCH,
    TYPE_TO_SEARCH,
    TYPE_A_NUMBER,
    TYPE_AN_ADDRESS,

    /** A number or address is typed: the suggestion row is all there is to show. */
    ONLY_SUGGESTION,
}

/** The error of a [NewChatState.startAction]. [who] is the name or number the user tapped. */
class NewChatException(val failure: NewChatFailure, val who: String) : Exception("new chat failed")

sealed interface NewChatEvent {
    data class SelectAccount(val key: String) : NewChatEvent

    /** Starts (or opens) the chat with [identifier]. [who] is what the user tapped, for messages. */
    data class Start(val identifier: String, val who: String) : NewChatEvent

    /** Stops waiting for the bridge. It may still make the chat, which then arrives like any other chat from the bridge. */
    data object CancelStart : NewChatEvent
    data object Retry : NewChatEvent
    data object ClearQuery : NewChatEvent
    data object DismissError : NewChatEvent
}
