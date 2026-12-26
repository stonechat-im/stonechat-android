/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.test

import ca.gureet.stonechat.features.networks.api.NetworksCount
import ca.gureet.stonechat.features.networks.api.NetworksSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

/** Counts nothing until [counts] has a value, as the registry before its saved state is read. */
class FakeNetworksSummary(
    initialCounts: NetworksCount? = null,
    initialSignedOutNetworks: List<String> = emptyList(),
) : NetworksSummary {
    val counts = MutableStateFlow(initialCounts)
    val signedOutNetworks = MutableStateFlow(initialSignedOutNetworks)

    override fun counts(): Flow<NetworksCount> = counts.filterNotNull()

    override fun signedOutNetworks(): Flow<List<String>> = signedOutNetworks
}
