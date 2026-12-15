/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.chatlook

import ca.gureet.stonechat.features.networks.api.NetworkBadge
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChatNetworkLabelTest {
    private val whatsApp = NetworkBadge(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = null)

    @Test
    fun `a chat outside every network has no label`() {
        assertThat(chatNetworkLabel(badge = null, isDm = false, joinedMembersCount = 4)).isNull()
    }

    @Test
    fun `a group shows the network and the people`() {
        assertThat(chatNetworkLabel(whatsApp, isDm = false, joinedMembersCount = 4))
            .isEqualTo(ChatNetworkLabel(networkName = "WhatsApp", peopleCount = 4))
    }

    @Test
    fun `a direct chat shows the network alone`() {
        assertThat(chatNetworkLabel(whatsApp, isDm = true, joinedMembersCount = 2))
            .isEqualTo(ChatNetworkLabel(networkName = "WhatsApp", peopleCount = null))
    }

    @Test
    fun `a group with one member shows the network alone`() {
        assertThat(chatNetworkLabel(whatsApp, isDm = false, joinedMembersCount = 1)?.peopleCount).isNull()
        assertThat(chatNetworkLabel(whatsApp, isDm = false, joinedMembersCount = 0)?.peopleCount).isNull()
    }

    @Test
    fun `a blank network name has no label`() {
        assertThat(chatNetworkLabel(whatsApp.copy(name = "  "), isDm = false, joinedMembersCount = 4)).isNull()
    }

    @Test
    fun `A01-23 - new lines and runs of spaces in a name become one space`() {
        assertThat(cleanNetworkName("  Signal\n  Private\tMessenger \r\n")).isEqualTo("Signal Private Messenger")
    }

    @Test
    fun `A01-23 - direction overrides, zero width marks and other control characters are dropped`() {
        assertThat(cleanNetworkName("What\u202Esapp\u200B\u0000")).isEqualTo("Whatsapp")
        assertThat(cleanNetworkName("\u2028\u2029\uE000\uD800")).isEmpty()
    }

    @Test
    fun `A01-23 - an emoji stays whole, and a long name is cut at the limit, not inside an emoji`() {
        assertThat(cleanNetworkName("Chat \uD83D\uDE00")).isEqualTo("Chat \uD83D\uDE00")
        val cut = cleanNetworkName("\uD83D\uDE00".repeat(NETWORK_NAME_MAX_LENGTH + 10))
        assertThat(cut.codePointCount(0, cut.length)).isEqualTo(NETWORK_NAME_MAX_LENGTH)
        assertThat(cleanNetworkName("a".repeat(500))).hasLength(NETWORK_NAME_MAX_LENGTH)
    }

    @Test
    fun `A01-23 - a name of nothing but control characters has no label`() {
        assertThat(chatNetworkLabel(whatsApp.copy(name = "\u202E\n"), isDm = false, joinedMembersCount = 4)).isNull()
    }

    @Test
    fun `the name is trimmed and a huge count is capped`() {
        val label = chatNetworkLabel(whatsApp.copy(name = " Signal "), isDm = false, joinedMembersCount = Long.MAX_VALUE)
        assertThat(label).isEqualTo(ChatNetworkLabel(networkName = "Signal", peopleCount = Int.MAX_VALUE))
    }
}
