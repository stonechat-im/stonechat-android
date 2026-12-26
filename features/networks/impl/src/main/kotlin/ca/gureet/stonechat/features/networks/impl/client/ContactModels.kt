/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

import ca.gureet.stonechat.features.networks.impl.origin.cleanBridgeText
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// M17: the parts of the provisioning API that start a chat: capabilities, contacts, search and create_dm.

/** The calls the New chat screen makes. [ProvisioningClient] in the app, a fake in tests. */
internal interface BridgeChatApi {
    /** What the bridge can do to find people and start chats with them. */
    suspend fun chatCapabilities(bridgeUrl: String): BridgeResult<ChatCapabilities>

    /** The login's contacts on the network. Only for bridges that say [ChatCapabilities.contactList]. */
    suspend fun contacts(bridgeUrl: String, loginId: String): BridgeResult<List<BridgeUser>>

    /** People on the network that match [query]. Only for bridges that say [ChatCapabilities.search]. */
    suspend fun searchUsers(bridgeUrl: String, loginId: String, query: String): BridgeResult<List<BridgeUser>>

    /**
     * Opens the chat with [identifier] (a Matrix ID of the bridge's ghost, a network ID, a phone number, a username or an
     * email), making it when there is none. The answer always has a [BridgeUser.dmRoomId]. Safe to repeat.
     */
    suspend fun createDm(bridgeUrl: String, loginId: String, identifier: String): BridgeResult<BridgeUser>
}

/** mautrix-go's `ResolveIdentifierCapabilities`. Everything is false when the bridge does not say. */
internal data class ChatCapabilities(
    val createDm: Boolean = false,
    val lookupPhone: Boolean = false,
    val lookupEmail: Boolean = false,
    val lookupUsername: Boolean = false,
    val contactList: Boolean = false,
    val search: Boolean = false,
)

/** A person on a network, as the bridge describes them. Personal data: never log it. */
internal data class BridgeUser(
    /** The network's own ID of the person. */
    val id: String,
    val name: String?,
    /** An `mxc://` URL on the user's homeserver. */
    val avatarMxcUrl: String?,
    /** `tel:+…`, `mailto:…`, `telegram:…` and so on. */
    val identifiers: List<String>,
    /** The bridge's Matrix user for this person. */
    val ghostUserId: UserId?,
    /** The chat with this person, when there is one. */
    val dmRoomId: RoomId?,
) {
    /** What `create_dm` is asked with: the ghost's Matrix ID when known, which every bridge understands. */
    val chatIdentifier: String get() = ghostUserId?.value ?: id

    override fun toString() = "BridgeUser(<redacted>, hasRoom=${dmRoomId != null})"
}

@Serializable
internal data class CapabilitiesDto(
    @SerialName("resolve_identifier") val resolveIdentifier: ResolveCapabilitiesDto? = null,
)

@Serializable
internal data class ResolveCapabilitiesDto(
    @SerialName("create_dm") val createDm: Boolean = false,
    @SerialName("lookup_phone") val lookupPhone: Boolean = false,
    @SerialName("lookup_email") val lookupEmail: Boolean = false,
    @SerialName("lookup_username") val lookupUsername: Boolean = false,
    @SerialName("contact_list") val contactList: Boolean = false,
    val search: Boolean = false,
)

@Serializable
internal data class BridgeUserDto(
    val id: String = "",
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val identifiers: List<String?>? = null,
    val mxid: String? = null,
    @SerialName("dm_room_mxid") val dmRoomMxid: String? = null,
)

/** Go writes an empty slice that was never made as `null`, so the list is nullable. */
@Serializable
internal data class ContactListDto(val contacts: List<BridgeUserDto?>? = null)

@Serializable
internal data class SearchResultsDto(val results: List<BridgeUserDto?>? = null)

internal fun CapabilitiesDto.toChatCapabilities() = resolveIdentifier.let {
    ChatCapabilities(
        createDm = it?.createDm == true,
        lookupPhone = it?.lookupPhone == true,
        lookupEmail = it?.lookupEmail == true,
        lookupUsername = it?.lookupUsername == true,
        contactList = it?.contactList == true,
        search = it?.search == true,
    )
}

/** Null for an entry with no ID: nothing could be asked about it. Names are bridge text and are cleaned like the others. */
internal fun BridgeUserDto.toBridgeUser(): BridgeUser? {
    if (id.isBlank()) return null
    return BridgeUser(
        id = id,
        name = name?.let(::cleanBridgeText)?.takeIf { it.isNotBlank() },
        avatarMxcUrl = avatarUrl?.takeIf { it.startsWith("mxc://") },
        identifiers = identifiers.orEmpty().filterNotNull().map(::cleanBridgeText).filter { it.isNotBlank() },
        ghostUserId = mxid?.takeIf { MatrixPatterns.isUserId(it) }?.let(::UserId),
        dmRoomId = dmRoomMxid?.takeIf { it.isNotEmpty() }?.toRoomIdOrNull(),
    )
}
