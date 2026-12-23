/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import androidx.compose.runtime.Immutable
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.NetworkLogin
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeUser
import ca.gureet.stonechat.features.networks.impl.client.ChatCapabilities
import ca.gureet.stonechat.features.networks.impl.origin.cleanBridgeText
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize

// M17: the rules of the New chat screen that need no screen: which accounts to offer, what a typed text can be, which
// contacts it matches and how a person is shown.

/** One account of the user that New chat can send with: a chip. */
@Immutable
data class NewChatAccount(
    val bridgeUrl: String,
    /** May be a phone number: never log it, never put it in saved state. */
    val loginId: String,
    val networkName: String,
    /** The account's own name on the network, only when the network has more than one account. Personal data. */
    val accountName: String?,
) {
    /** Stands for the account in this screen's memory. */
    val key: String get() = "$bridgeUrl $loginId"

    override fun toString() = "NewChatAccount(network=$networkName, <redacted>)"
}

/** Every signed-in account, networks in the registry's order, a network's connected accounts first. */
internal fun newChatAccounts(networks: List<Network>): List<NewChatAccount> = networks.flatMap { network ->
    network.logins
        .sortedBy { if (it.state == LoginState.Connected) 0 else 1 }
        .map { login ->
            NewChatAccount(
                bridgeUrl = network.bridgeUrl,
                loginId = login.id,
                networkName = network.name,
                accountName = if (network.logins.size > 1) login.shownName() else null,
            )
        }
}

private fun NetworkLogin.shownName(): String = listOfNotNull(profile.phone, profile.username, profile.name, name)
    .map(::cleanBridgeText)
    .firstOrNull { it.isNotBlank() }
    ?: id

/** True when the bridge can start chats and gives a way to find someone to start one with. */
internal val ChatCapabilities.canStartChats: Boolean
    get() = createDm && (contactList || search || lookupPhone || lookupUsername || lookupEmail)

/** What the typed text can be on the network, when it is not a contact's name. */
@Immutable
sealed interface TypedTarget {
    /** What `create_dm` is asked with, and what the row says. */
    val identifier: String

    data class Phone(override val identifier: String) : TypedTarget
    data class Username(override val identifier: String) : TypedTarget
    data class Email(override val identifier: String) : TypedTarget
}

private const val PHONE_SEPARATORS = " -.()"
private val PHONE_DIGITS = 7..15
private const val MIN_LOCAL_NUMBER_DIGITS = 6
private val USERNAME = Regex("[A-Za-z0-9._-]{3,64}")
private val EMAIL = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")

private fun Char.isAsciiDigit() = this in '0'..'9'

/**
 * The international number in [query], as `+` and digits, or null. It must start with `+` and a country code: a number
 * without one could reach someone else.
 */
internal fun phoneNumberOf(query: String): String? {
    val trimmed = query.trim()
    if (!trimmed.startsWith("+")) return null
    val rest = trimmed.drop(1)
    if (rest.any { !it.isAsciiDigit() && it !in PHONE_SEPARATORS }) return null
    val digits = rest.filter { it.isAsciiDigit() }
    return "+$digits".takeIf { digits.length in PHONE_DIGITS && digits.first() != '0' }
}

/** A phone number typed without `+`. */
internal fun isNumberWithoutCountryCode(query: String): Boolean {
    val trimmed = query.trim()
    return trimmed.all { it.isAsciiDigit() || it in PHONE_SEPARATORS } && trimmed.count { it.isAsciiDigit() } >= MIN_LOCAL_NUMBER_DIGITS
}

/** What the bridge can look [query] up as, or null. */
internal fun typedTarget(query: String, capabilities: ChatCapabilities): TypedTarget? {
    val trimmed = query.trim()
    val phone = phoneNumberOf(trimmed)
    if (phone != null) return TypedTarget.Phone(phone).takeIf { capabilities.lookupPhone }
    if (capabilities.lookupEmail && EMAIL.matches(trimmed)) return TypedTarget.Email(trimmed)
    if (capabilities.lookupUsername) {
        val username = trimmed.removePrefix("@")
        if (USERNAME.matches(username) && username.any { it.isLetter() }) return TypedTarget.Username(username)
    }
    return null
}

/** The digits of [text] when it is written like a phone number, else null. */
private fun phoneDigits(text: String): String? = text
    .takeIf { it.all { char -> char.isAsciiDigit() || char == '+' || char in PHONE_SEPARATORS } }
    ?.filter { it.isAsciiDigit() }

/** True when a contact matches what is typed: by name, by username, or by a part of the phone number. */
internal fun BridgeUser.matches(query: String): Boolean {
    val text = query.trim().removePrefix("@")
    if (text.isEmpty()) return true
    if (name?.contains(text, ignoreCase = true) == true) return true
    if (identifiers.any { it.substringAfter(':').contains(text, ignoreCase = true) }) return true
    val digits = phoneDigits(text) ?: return false
    return digits.length >= 3 && identifiers.any { it.startsWith("tel:") && it.filter(Char::isDigit).contains(digits) }
}

/** `tel:+15550100` reads as the number, `telegram:name` as `@name`. */
internal fun displayIdentifier(identifier: String): String {
    val scheme = identifier.substringBefore(':', missingDelimiterValue = "")
    val value = identifier.substringAfter(':')
    return when (scheme) {
        "", "tel", "mailto" -> value
        else -> "@$value"
    }
}

/** One person in the list. Personal data: never log it. */
@Immutable
data class PersonRow(
    /** What `create_dm` is asked with. */
    val identifier: String,
    val title: String,
    val subtitle: String?,
    val avatar: AvatarData,
) {
    override fun toString() = "PersonRow(<redacted>)"
}

internal fun BridgeUser.toPersonRow(): PersonRow {
    val shown = identifiers.firstOrNull()?.let(::displayIdentifier)
    val title = name ?: shown ?: id
    return PersonRow(
        identifier = chatIdentifier,
        title = title,
        subtitle = shown?.takeIf { it != title },
        avatar = AvatarData(id = chatIdentifier, name = title, url = avatarMxcUrl, size = AvatarSize.UserListItem),
    )
}

/** An address book in the order a person reads it: names first, A to Z, then the rest. Each person once. */
internal fun List<BridgeUser>.sortedForList(): List<BridgeUser> = distinctBy { it.chatIdentifier }
    .sortedWith(compareBy<BridgeUser> { it.name == null }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name ?: it.id })

/** Why a search, a contact list or a new chat did not work, as far as the screen words it. */
@Immutable
sealed interface NewChatFailure {
    /** The network has nobody by that number or name. */
    data object NotOnNetwork : NewChatFailure

    /** The account is signed out of the network. */
    data object Disconnected : NewChatFailure
    data object Unreachable : NewChatFailure
    data object TimedOut : NewChatFailure

    /** The bridge made the chat and the app could not join it. */
    data object CreatedNotOpened : NewChatFailure
    data object Unsupported : NewChatFailure

    /** The bridge said no. [message] is its own words, cleaned, or null. */
    data class Refused(val message: String?) : NewChatFailure
}

internal fun BridgeError.toNewChatFailure(): NewChatFailure {
    fun refused(message: String?) = NewChatFailure.Refused(message?.let(::cleanBridgeText)?.takeIf { it.isNotBlank() })
    return when (this) {
        BridgeError.Unreachable, BridgeError.RefusedRequest -> NewChatFailure.Unreachable
        BridgeError.TimedOut -> NewChatFailure.TimedOut
        BridgeError.NotSupported -> NewChatFailure.Unsupported
        // mautrix-go words an unknown login_id this way; any other 404 is about the person looked up.
        is BridgeError.NotFound -> if (message == "Login not found") NewChatFailure.Disconnected else NewChatFailure.NotOnNetwork
        is BridgeError.NotAllowed -> if (message == "Login is not logged in") NewChatFailure.Disconnected else refused(message)
        is BridgeError.ServerError -> if (errcode == "FI.MAU.NOT_LOGGED_IN") NewChatFailure.Disconnected else refused(message)
        is BridgeError.BadStep -> refused(message)
        is BridgeError.MissingCapability -> refused(message)
        BridgeError.Unauthorised, BridgeError.MalformedAnswer -> refused(null)
    }
}
