/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.networks.api.NetworksSessionStarter
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.BridgeUser
import ca.gureet.stonechat.features.networks.impl.client.ChatCapabilities
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val SEARCH_DELAY_MS = 400L
private const val MIN_SEARCH_LENGTH = 2

/** The New chat screen. See [NewChatScreenPresenter]. */
@Inject
class NewChatPresenter(
    session: NetworksSession,
    matrixClient: MatrixClient,
    starter: NetworksSessionStarter,
) : Presenter<NewChatState> {
    private val presenter = NewChatScreenPresenter(SessionNewChatBackend(session, matrixClient, starter))

    @Composable
    override fun present(): NewChatState = presenter.present()
}

/** Something asked of a bridge. */
private sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
    data class Failed(val failure: NewChatFailure) : Load<Nothing>
}

private data class Search(val accountKey: String, val query: String, val load: Load<List<BridgeUser>>)

private inline fun <T, R> BridgeResult<T>.toLoad(transform: (T) -> R): Load<R> = when (this) {
    is BridgeResult.Success -> Load.Done(transform(value))
    is BridgeResult.Failure -> Load.Failed(error.toNewChatFailure())
}

/**
 * The New chat screen's logic, over [NewChatBackend].
 *
 * What the bridges answered is kept in fields, not in the composition, so it is still there when the user comes back
 * from Element's screen.
 */
internal class NewChatScreenPresenter(
    private val backend: NewChatBackend,
    private val searchDelayMs: Long = SEARCH_DELAY_MS,
) : Presenter<NewChatState> {
    private val queryState = TextFieldState()
    private var selectedKey by mutableStateOf<String?>(null)

    /** By bridge URL. */
    private val capabilities = mutableStateMapOf<String, Load<ChatCapabilities>>()

    /** By account key. */
    private val contacts = mutableStateMapOf<String, Load<List<BridgeUser>>>()
    private var search by mutableStateOf<Search?>(null)
    private var retries by mutableIntStateOf(0)

    @Composable
    override fun present(): NewChatState {
        val scope = rememberCoroutineScope()
        val networks by backend.networks.collectAsState()
        var startAction by remember { mutableStateOf<AsyncAction<RoomId>>(AsyncAction.Uninitialized) }
        var startJob by remember { mutableStateOf<Job?>(null) }

        val all = remember(networks) { newChatAccounts(networks) }
        // An account is offered until its bridge says it cannot start chats.
        val accounts = all.filterNot { account ->
            val answer = capabilities[account.bridgeUrl]
            answer is Load.Done && !answer.value.canStartChats
        }
        val selected = accounts.firstOrNull { it.key == selectedKey } ?: accounts.firstOrNull()
        val bridgeUrls = remember(all) { all.map { it.bridgeUrl }.distinct() }

        LaunchedEffect(bridgeUrls, retries) {
            bridgeUrls.filter { capabilities[it] !is Load.Done }.forEach { url ->
                launch { loadCapabilities(url) }
            }
        }

        val answer = selected?.let { capabilities[it.bridgeUrl] }
        val selectedCapabilities = (answer as? Load.Done)?.value

        LaunchedEffect(selected?.key, selectedCapabilities?.contactList, retries) {
            val account = selected ?: return@LaunchedEffect
            if (selectedCapabilities?.contactList != true || contacts[account.key] is Load.Done) return@LaunchedEffect
            contacts[account.key] = Load.Loading
            contacts[account.key] = backend.chatApi.contacts(account.bridgeUrl, account.loginId).toLoad { it.sortedForList() }
        }

        val query = queryState.text.toString().trim()
        val searching = selectedCapabilities?.search == true && query.length >= MIN_SEARCH_LENGTH
        LaunchedEffect(selected?.key, query, searching, retries) {
            val account = selected ?: return@LaunchedEffect
            if (!searching) return@LaunchedEffect
            // This account's last answer, when there is one.
            val last = search?.takeIf { it.accountKey == account.key && it.load is Load.Done }
            if (last?.query == query) return@LaunchedEffect
            delay(searchDelayMs)
            // The last results stay up while the next are asked for.
            if (last == null) search = Search(account.key, query, Load.Loading)
            search = Search(account.key, query, backend.chatApi.searchUsers(account.bridgeUrl, account.loginId, query).toLoad { it })
        }

        val people = when {
            selected == null -> People.Loading
            answer is Load.Failed -> People.Failed(answer.failure)
            selectedCapabilities == null -> People.Loading
            else -> people(
                capabilities = selectedCapabilities,
                query = query,
                contacts = contacts[selected.key],
                search = search?.takeIf { it.accountKey == selected.key },
                searching = searching,
            )
        }
        val suggestion = selectedCapabilities?.let { offered ->
            typedTarget(query, offered)?.let { Suggestion.Chat(it) }
                ?: Suggestion.NeedsCountryCode.takeIf { offered.lookupPhone && isNumberWithoutCountryCode(query) }
        }

        fun handleEvent(event: NewChatEvent) {
            when (event) {
                is NewChatEvent.SelectAccount -> selectedKey = event.key
                is NewChatEvent.Start -> {
                    val account = selected ?: return
                    // One chat at a time: a second tap while the bridge works does nothing.
                    if (startAction is AsyncAction.Loading) return
                    startAction = AsyncAction.Loading
                    startJob = scope.launch { startAction = start(account, event.identifier, event.who) }
                }
                NewChatEvent.CancelStart -> {
                    startJob?.cancel()
                    if (startAction is AsyncAction.Loading) startAction = AsyncAction.Uninitialized
                }
                NewChatEvent.Retry -> retries++
                NewChatEvent.ClearQuery -> queryState.clearText()
                NewChatEvent.DismissError -> startAction = AsyncAction.Uninitialized
            }
        }

        return NewChatState(
            accounts = accounts.toImmutableList(),
            selectedKey = selected?.key,
            queryState = queryState,
            hint = hint(selectedCapabilities),
            suggestion = suggestion,
            people = if (people is People.Nobody && suggestion != null) People.Nobody(NobodyReason.ONLY_SUGGESTION) else people,
            startAction = startAction,
            nothingToOffer = accounts.isEmpty(),
            eventSink = ::handleEvent,
        )
    }

    private suspend fun loadCapabilities(bridgeUrl: String) {
        capabilities[bridgeUrl] = Load.Loading
        backend.ensureListed(bridgeUrl)
        capabilities[bridgeUrl] = when (val result = backend.chatApi.chatCapabilities(bridgeUrl)) {
            is BridgeResult.Success -> Load.Done(result.value)
            // A bridge too old to say: it is not offered.
            is BridgeResult.Failure -> if (result.error == BridgeError.NotSupported) {
                Load.Done(ChatCapabilities())
            } else {
                Load.Failed(result.error.toNewChatFailure())
            }
        }
    }

    private suspend fun start(account: NewChatAccount, identifier: String, who: String): AsyncAction<RoomId> {
        return when (val result = backend.chatApi.createDm(account.bridgeUrl, account.loginId, identifier)) {
            is BridgeResult.Success -> {
                val roomId = result.value.dmRoomId
                if (roomId != null && backend.enterRoom(roomId)) {
                    AsyncAction.Success(roomId)
                } else {
                    AsyncAction.Failure(NewChatException(NewChatFailure.CreatedNotOpened, who))
                }
            }
            is BridgeResult.Failure -> AsyncAction.Failure(NewChatException(result.error.toNewChatFailure(), who))
        }
    }
}

private fun hint(capabilities: ChatCapabilities?): SearchHint {
    if (capabilities == null) return SearchHint.SEARCH
    val names = capabilities.contactList || capabilities.search
    return when {
        capabilities.lookupPhone && names -> SearchHint.NAME_OR_NUMBER
        capabilities.lookupPhone -> SearchHint.NUMBER
        names -> SearchHint.NAME_OR_USERNAME
        else -> SearchHint.USERNAME_OR_EMAIL
    }
}

/** The list under the chips: the contacts that match what is typed, then what the network's search found. */
private fun people(
    capabilities: ChatCapabilities,
    query: String,
    contacts: Load<List<BridgeUser>>?,
    search: Search?,
    searching: Boolean,
): People {
    val known = (contacts as? Load.Done)?.value.orEmpty()
    val contactsPending = capabilities.contactList && (contacts == null || contacts is Load.Loading)
    if (query.isEmpty()) {
        return when {
            contactsPending -> People.Loading
            contacts is Load.Failed -> People.Failed(contacts.failure)
            known.isNotEmpty() -> People.Found(PeopleSource.CONTACTS, known.map { it.toPersonRow() }.toImmutableList())
            capabilities.contactList -> People.Nobody(NobodyReason.NO_CONTACTS)
            capabilities.search -> People.Nobody(NobodyReason.TYPE_TO_SEARCH)
            capabilities.lookupPhone -> People.Nobody(NobodyReason.TYPE_A_NUMBER)
            else -> People.Nobody(NobodyReason.TYPE_AN_ADDRESS)
        }
    }
    val matching = known.filter { it.matches(query) }
    val found = if (searching) (search?.load as? Load.Done)?.value.orEmpty() else emptyList()
    val rows = (matching + found).distinctBy { it.chatIdentifier }
    val searchPending = searching && (search == null || search.load is Load.Loading || search.query != query)
    return when {
        rows.isNotEmpty() -> People.Found(
            source = if (found.isEmpty()) PeopleSource.CONTACTS else PeopleSource.SEARCH,
            rows = rows.map { it.toPersonRow() }.toImmutableList(),
        )
        contactsPending || searchPending -> People.Loading
        searching && search?.load is Load.Failed -> People.Failed(search.load.failure)
        contacts is Load.Failed -> People.Failed(contacts.failure)
        capabilities.search && !searching && !capabilities.contactList -> People.Nobody(NobodyReason.TYPE_TO_SEARCH)
        capabilities.contactList || capabilities.search -> People.Nobody(NobodyReason.NO_MATCH)
        capabilities.lookupPhone -> People.Nobody(NobodyReason.TYPE_A_NUMBER)
        else -> People.Nobody(NobodyReason.TYPE_AN_ADDRESS)
    }
}
