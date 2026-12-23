/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.api.NetworksCount
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import ca.gureet.stonechat.features.networks.test.aNetwork
import ca.gureet.stonechat.features.networks.test.aNetworkLogin
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultNetworksSummaryTest {
    @Test
    fun `no networks counts nothing`() = runTest {
        assertThat(DefaultNetworksSummary(FakeBridgeRegistry()).counts().first()).isEqualTo(NetworksCount(0, 0))
    }

    @Test
    fun `logins are counted as the Networks screen sorts them, and bridges without a login are not`() = runTest {
        val registry = FakeBridgeRegistry(
            networks = listOf(
                aNetwork(
                    bridgeUrl = "https://bridges.example.org/whatsapp",
                    logins = listOf(
                        aNetworkLogin(id = "a", state = LoginState.Connected),
                        aNetworkLogin(id = "b", state = LoginState.BadCredentials),
                    ),
                ),
                aNetwork(
                    bridgeUrl = "https://bridges.example.org/signal",
                    networkId = "signal",
                    logins = listOf(aNetworkLogin(id = "c", state = LoginState.TransientDisconnect)),
                ),
                aNetwork(bridgeUrl = "https://bridges.example.org/telegram", networkId = "telegram", logins = emptyList()),
                aNetwork(
                    bridgeUrl = "https://bridges.example.org/discord",
                    networkId = "discord",
                    logins = emptyList(),
                    reachability = BridgeReachability.UNREACHABLE,
                ),
            ),
        )
        // Connected: a (connected) and c (reconnecting). Needs attention: b (signed out) and the unreachable bridge.
        assertThat(DefaultNetworksSummary(registry).counts().first()).isEqualTo(NetworksCount(connected = 2, needsAttention = 2))
    }

    @Test
    fun `the networks that signed the user out are named once each, whatever else is wrong with the others`() = runTest {
        val signedOut = aNetworkLogin(id = "a", state = LoginState.BadCredentials)
        val registry = FakeBridgeRegistry(
            networks = listOf(
                aNetwork(bridgeUrl = "https://bridges.example.org/whatsapp", name = "WhatsApp", logins = listOf(aNetworkLogin(id = "b"), signedOut)),
                aNetwork(bridgeUrl = "https://bridges.example.org/whatsapp-2", name = "WhatsApp", logins = listOf(signedOut)),
                aNetwork(
                    bridgeUrl = "https://bridges.example.org/signal",
                    name = "Signal",
                    logins = listOf(aNetworkLogin(id = "c", state = LoginState.TransientDisconnect), aNetworkLogin(id = "d", state = LoginState.UnknownError)),
                ),
                // Signed out before the bridge went down: still so.
                aNetwork(
                    bridgeUrl = "https://bridges.example.org/telegram",
                    name = "Telegram",
                    logins = listOf(signedOut),
                    reachability = BridgeReachability.UNREACHABLE,
                ),
                aNetwork(bridgeUrl = "https://bridges.example.org/discord", name = "Discord", logins = emptyList()),
            ),
        )
        assertThat(DefaultNetworksSummary(registry).signedOutNetworks().first()).containsExactly("WhatsApp", "Telegram").inOrder()
    }

    @Test
    fun `a sign-out that was only saved is not named until the bridge was asked again`() = runTest {
        val saved = aNetwork(
            name = "WhatsApp",
            logins = listOf(aNetworkLogin(state = LoginState.BadCredentials)),
            reachability = BridgeReachability.NOT_CHECKED,
        )
        val registry = FakeBridgeRegistry(networks = listOf(saved))
        assertThat(DefaultNetworksSummary(registry).signedOutNetworks().first()).isEmpty()
        registry.networks.value = listOf(saved.copy(reachability = BridgeReachability.REACHABLE))
        assertThat(DefaultNetworksSummary(registry).signedOutNetworks().first()).containsExactly("WhatsApp")
    }
}
