/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeUser
import ca.gureet.stonechat.features.networks.impl.client.ChatCapabilities
import ca.gureet.stonechat.features.networks.test.aNetwork
import ca.gureet.stonechat.features.networks.test.aNetworkLogin
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import org.junit.Test

private val WHATSAPP_LIKE = ChatCapabilities(createDm = true, lookupPhone = true, contactList = true)

private fun aPerson(
    id: String = "15550100",
    name: String? = "Test Person",
    identifiers: List<String> = listOf("tel:+15550100"),
    ghost: String? = null,
) = BridgeUser(id = id, name = name, avatarMxcUrl = null, identifiers = identifiers, ghostUserId = ghost?.let(::UserId), dmRoomId = null)

class NewChatModelTest {
    @Test
    fun `a number needs a plus and a country code`() {
        assertThat(phoneNumberOf(" +1 (555) 010-0100 ")).isEqualTo("+15550100100")
        assertThat(phoneNumberOf("+44.7700.900188")).isEqualTo("+447700900188")
        assertThat(phoneNumberOf("07700900188")).isNull()
        assertThat(phoneNumberOf("+0770090018")).isNull()
        assertThat(phoneNumberOf("+12345")).isNull()
        assertThat(phoneNumberOf("+1555010010012345")).isNull()
        assertThat(phoneNumberOf("+1555abc0100")).isNull()
        assertThat(isNumberWithoutCountryCode("07700 900188")).isTrue()
        assertThat(isNumberWithoutCountryCode("12345")).isFalse()
        assertThat(isNumberWithoutCountryCode("+447700900188")).isFalse()
        assertThat(isNumberWithoutCountryCode("Test 123456")).isFalse()
    }

    @Test
    fun `typed text is only what the bridge can look up`() {
        assertThat(typedTarget("+1 555 010 0100", WHATSAPP_LIKE)).isEqualTo(TypedTarget.Phone("+15550100100"))
        assertThat(typedTarget("+1 555 010 0100", ChatCapabilities(createDm = true, lookupUsername = true))).isNull()
        assertThat(typedTarget("Test Person", WHATSAPP_LIKE)).isNull()
        val usernames = ChatCapabilities(createDm = true, lookupUsername = true, lookupEmail = true)
        assertThat(typedTarget("@some_name", usernames)).isEqualTo(TypedTarget.Username("some_name"))
        assertThat(typedTarget("person@example.org", usernames)).isEqualTo(TypedTarget.Email("person@example.org"))
        assertThat(typedTarget("two words", usernames)).isNull()
        assertThat(typedTarget("12345", usernames)).isNull()
        assertThat(typedTarget("ab", usernames)).isNull()
    }

    @Test
    fun `contacts match by name, identifier or part of a number`() {
        val person = aPerson(name = "Test Person", identifiers = listOf("tel:+15550100100"))
        assertThat(person.matches("")).isTrue()
        assertThat(person.matches("person")).isTrue()
        assertThat(person.matches("010 0100")).isTrue()
        assertThat(person.matches("+1 (555)")).isTrue()
        assertThat(person.matches("99")).isFalse()
        assertThat(person.matches("nobody")).isFalse()
        assertThat(aPerson(name = null, identifiers = listOf("telegram:some_name")).matches("@some")).isTrue()
    }

    @Test
    fun `a person's row asks for the ghost and reads the identifier plainly`() {
        val row = aPerson(ghost = "@whatsapp_15550100:example.org").toPersonRow()
        assertThat(row.identifier).isEqualTo("@whatsapp_15550100:example.org")
        assertThat(row.title).isEqualTo("Test Person")
        assertThat(row.subtitle).isEqualTo("+15550100")

        val unnamed = aPerson(name = null).toPersonRow()
        assertThat(unnamed.identifier).isEqualTo("15550100")
        assertThat(unnamed.title).isEqualTo("+15550100")
        assertThat(unnamed.subtitle).isNull()

        assertThat(displayIdentifier("mailto:person@example.org")).isEqualTo("person@example.org")
        assertThat(displayIdentifier("telegram:some_name")).isEqualTo("@some_name")
        assertThat(row.toString()).doesNotContain("Test")
    }

    @Test
    fun `the list is named people first, A to Z, each once`() {
        val people = listOf(
            aPerson(id = "3", name = null),
            aPerson(id = "2", name = "bo"),
            aPerson(id = "1", name = "Al"),
            aPerson(id = "2", name = "bo"),
        )
        assertThat(people.sortedForList().map { it.id }).containsExactly("1", "2", "3").inOrder()
    }

    @Test
    fun `each login is an account, connected first, named only when there are two`() {
        val one = aNetwork()
        val two = aNetwork(
            bridgeUrl = "https://bridges.example.org/other",
            name = "Other",
            logins = listOf(
                aNetworkLogin(id = "a", name = "First", state = LoginState.BadCredentials),
                aNetworkLogin(id = "b", name = "Second"),
            ),
        )
        val none = aNetwork(bridgeUrl = "https://bridges.example.org/none", logins = emptyList())

        val accounts = newChatAccounts(listOf(one, two, none))

        assertThat(accounts.map { it.loginId }).containsExactly("login-1", "b", "a").inOrder()
        assertThat(accounts.map { it.accountName }).containsExactly(null, "Second", "First").inOrder()
        assertThat(accounts.first().toString()).doesNotContain("login-1")
    }

    @Test
    fun `a bridge is offered only when it can find someone and start the chat`() {
        assertThat(ChatCapabilities().canStartChats).isFalse()
        assertThat(ChatCapabilities(createDm = true).canStartChats).isFalse()
        assertThat(ChatCapabilities(contactList = true).canStartChats).isFalse()
        assertThat(WHATSAPP_LIKE.canStartChats).isTrue()
        assertThat(ChatCapabilities(createDm = true, search = true).canStartChats).isTrue()
    }

    @Test
    fun `bridge errors become what the screen can say`() {
        assertThat(BridgeError.NotFound("Login not found").toNewChatFailure()).isEqualTo(NewChatFailure.Disconnected)
        assertThat(BridgeError.NotFound("not on the network").toNewChatFailure()).isEqualTo(NewChatFailure.NotOnNetwork)
        assertThat(BridgeError.NotAllowed("Login is not logged in").toNewChatFailure()).isEqualTo(NewChatFailure.Disconnected)
        assertThat(BridgeError.NotAllowed("No").toNewChatFailure()).isEqualTo(NewChatFailure.Refused("No"))
        assertThat(BridgeError.TimedOut.toNewChatFailure()).isEqualTo(NewChatFailure.TimedOut)
        assertThat(BridgeError.Unreachable.toNewChatFailure()).isEqualTo(NewChatFailure.Unreachable)
        assertThat(BridgeError.NotSupported.toNewChatFailure()).isEqualTo(NewChatFailure.Unsupported)
        assertThat(BridgeError.MalformedAnswer.toNewChatFailure()).isEqualTo(NewChatFailure.Refused(null))
    }
}
