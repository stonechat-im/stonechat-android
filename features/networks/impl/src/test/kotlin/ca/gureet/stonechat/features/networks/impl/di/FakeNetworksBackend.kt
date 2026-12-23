/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.di

import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.Whoami
import ca.gureet.stonechat.features.networks.impl.login.FakeBridgeLoginApi
import ca.gureet.stonechat.features.networks.impl.manual.AddBridgeResult
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** A [NetworksBackend] for the presenter tests. */
internal class FakeNetworksBackend(
    networks: List<Network> = emptyList(),
    /** Which bridges the session may call now. */
    var isListedResult: (String) -> Boolean = { true },
) : NetworksBackend {
    override val networks = MutableStateFlow(networks)
    override val manualBridgeUrls = MutableStateFlow<List<String>>(emptyList())
    override val loginApi = FakeBridgeLoginApi()

    override fun isListed(bridgeUrl: String) = isListedResult(bridgeUrl)

    var refreshCount = 0
        private set

    /** When set, refresh() waits for it. */
    var refreshGate: CompletableDeferred<Unit>? = null

    /** One gate per refresh call, used before [refreshGate]. */
    val refreshGates = ArrayDeque<CompletableDeferred<Unit>>()

    /** Runs at the end of each refresh, to change what the session knows. */
    var onRefresh: () -> Unit = {}
    var refreshResult = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1)

    override suspend fun refresh(): RefreshResult {
        refreshCount++
        (refreshGates.removeFirstOrNull() ?: refreshGate)?.await()
        onRefresh()
        return refreshResult
    }

    var whoamiResult: (String) -> BridgeResult<Whoami> = { BridgeResult.Failure(BridgeError.Unreachable) }

    override suspend fun whoami(bridgeUrl: String) = whoamiResult(bridgeUrl)

    /** What the homeserver says about the bot's device keys. */
    var deviceKeysResult: Boolean? = false

    override suspend fun hasDeviceKeys(userId: UserId) = deviceKeysResult

    var requestRefreshCount = 0
        private set

    override fun requestRefresh() {
        requestRefreshCount++
    }

    val addCalls = mutableListOf<String>()
    var addGate: CompletableDeferred<Unit>? = null
    var addResult: (String) -> AddBridgeResult = { AddBridgeResult.Added(it, "Telegram") }

    override suspend fun addManualBridge(bridgeUrl: String): AddBridgeResult {
        addCalls += bridgeUrl
        addGate?.await()
        val result = addResult(bridgeUrl)
        if (result is AddBridgeResult.Added) manualBridgeUrls.value += bridgeUrl
        return result
    }

    val removeCalls = mutableListOf<String>()

    override suspend fun removeManualBridge(bridgeUrl: String) {
        removeCalls += bridgeUrl
        manualBridgeUrls.value -= bridgeUrl
        networks.value = networks.value.filter { it.bridgeUrl != bridgeUrl }
    }
}
