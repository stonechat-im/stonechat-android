/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * Preview states: 0 WhatsApp's contacts (the mockup), 1 a new number typed, 2 a number without its country code,
 * 3 Instagram's search results, 4 Instagram before anything is typed, 5 loading, 6 the bridge cannot be reached,
 * 7 the chat being made, 8 a number that is not on the network. New states go at the end.
 */
class NewChatStateProvider : PreviewParameterProvider<NewChatState> {
    override val values: Sequence<NewChatState>
        get() = sequenceOf(
            aNewChatState(),
            aNewChatState(
                query = "+44 7700 900188",
                suggestion = Suggestion.Chat(TypedTarget.Phone("+447700900188")),
                people = People.Nobody(NobodyReason.ONLY_SUGGESTION),
            ),
            aNewChatState(
                query = "07700 900188",
                suggestion = Suggestion.NeedsCountryCode,
                people = People.Nobody(NobodyReason.ONLY_SUGGESTION),
            ),
            aNewChatState(
                selected = 1,
                query = "am",
                hint = SearchHint.NAME_OR_USERNAME,
                people = People.Found(PeopleSource.SEARCH, persistentListOf(aPersonRow("Amara Nwosu", null), aPersonRow("Amir Haddad", null))),
            ),
            aNewChatState(selected = 1, hint = SearchHint.NAME_OR_USERNAME, people = People.Nobody(NobodyReason.TYPE_TO_SEARCH)),
            aNewChatState(hint = SearchHint.SEARCH, people = People.Loading),
            aNewChatState(people = People.Failed(NewChatFailure.Unreachable)),
            aNewChatState(startAction = AsyncAction.Loading),
            aNewChatState(startAction = AsyncAction.Failure(NewChatException(NewChatFailure.NotOnNetwork, "+447700900188"))),
        )
}

internal fun aPersonRow(name: String, subtitle: String?) = PersonRow(
    identifier = name,
    title = name,
    subtitle = subtitle,
    avatar = AvatarData(id = name, name = name, url = null, size = AvatarSize.UserListItem),
)

private fun anAccount(network: String) = NewChatAccount(
    bridgeUrl = "https://bridges.example.org/${network.lowercase()}",
    loginId = "login",
    networkName = network,
    accountName = null,
)

internal fun aNewChatState(
    accounts: ImmutableList<NewChatAccount> = persistentListOf(anAccount("WhatsApp"), anAccount("Instagram")),
    selected: Int = 0,
    query: String = "",
    hint: SearchHint = SearchHint.NAME_OR_NUMBER,
    suggestion: Suggestion? = null,
    people: People = People.Found(
        PeopleSource.CONTACTS,
        persistentListOf(
            aPersonRow("Amara Nwosu", "+44 7700 900142"),
            aPersonRow("Ben Achterberg", "+44 7700 900178"),
            aPersonRow("Jo Lindqvist", "+44 7700 900105"),
            aPersonRow("Mum", "+44 7700 900117"),
            aPersonRow("Noor Haddad", "+44 7700 900163"),
        ),
    ),
    startAction: AsyncAction<RoomId> = AsyncAction.Uninitialized,
    nothingToOffer: Boolean = false,
    eventSink: (NewChatEvent) -> Unit = {},
) = NewChatState(
    accounts = accounts,
    selectedKey = accounts.getOrNull(selected)?.key,
    queryState = TextFieldState(initialText = query),
    hint = hint,
    suggestion = suggestion,
    people = people,
    startAction = startAction,
    nothingToOffer = nothingToOffer,
    eventSink = eventSink,
)
