/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.di

import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.NetworksSessionStarter
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.client.BridgeLoginApi
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.Whoami
import ca.gureet.stonechat.features.networks.impl.manual.AddBridgeResult
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.StateFlow

/** What the Networks screens need from the session, so that their presenters can be tested with a fake. */
internal interface NetworksBackend {
    val networks: StateFlow<List<Network>>

    /** The bridges the user added by hand. */
    val manualBridgeUrls: StateFlow<List<String>>

    val loginApi: BridgeLoginApi

    /** True when the session may call [bridgeUrl] now: discovery listed it in this run, or the user added it. */
    fun isListed(bridgeUrl: String): Boolean

    suspend fun refresh(): RefreshResult

    /** What one bridge says about itself and the user now. The bridge must be [isListed]. */
    suspend fun whoami(bridgeUrl: String): BridgeResult<Whoami>

    /** Whether a bridge's bot has published device keys. Null when the homeserver could not be asked. */
    suspend fun hasDeviceKeys(userId: UserId): Boolean?

    /** Asks the session's loop for a refresh with retries, and returns at once. */
    fun requestRefresh()

    /** Checks and adds a bridge address the user typed in and confirmed. */
    suspend fun addManualBridge(bridgeUrl: String): AddBridgeResult

    /** Removes a bridge the user added, and takes it off the list at once. */
    suspend fun removeManualBridge(bridgeUrl: String)
}

/** [NetworksBackend] over the session's [NetworksSession]. */
internal class SessionNetworksBackend(
    private val session: NetworksSession,
    private val starter: NetworksSessionStarter,
) : NetworksBackend {
    override val networks: StateFlow<List<Network>> get() = session.registry.networks
    override val manualBridgeUrls: StateFlow<List<String>> get() = session.manualBridges.bridgeUrls
    override val loginApi: BridgeLoginApi get() = session.provisioningClient

    override fun isListed(bridgeUrl: String) = session.discoveredBridges.contains(bridgeUrl)

    override suspend fun refresh() = session.registry.refresh()

    override suspend fun whoami(bridgeUrl: String) = session.provisioningClient.whoami(bridgeUrl)

    override suspend fun hasDeviceKeys(userId: UserId) = session.deviceKeys.hasDeviceKeys(userId)

    override fun requestRefresh() = starter.requestRefresh()

    override suspend fun addManualBridge(bridgeUrl: String) = session.manualBridges.add(
        address = bridgeUrl,
        whoami = { session.provisioningClient.probeWhoami(it) },
        isPublished = session.discoveredBridges::contains,
    )

    override suspend fun removeManualBridge(bridgeUrl: String) {
        session.manualBridges.remove(bridgeUrl)
        session.registry.forgetBridge(bridgeUrl)
    }
}
