/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

import kotlinx.coroutines.flow.Flow

/** M13b: how many network accounts are connected and how many need attention, by the Networks screen's own sorting. */
data class NetworksCount(
    val connected: Int,
    val needsAttention: Int,
)

/** What the registry knows about the user's accounts, in short, for the screens outside Networks. */
interface NetworksSummary {
    /** M13b: the Settings row's second line ("3 connected, 1 needs attention"). */
    fun counts(): Flow<NetworksCount>

    /**
     * The inbox's banner: the names of the networks that signed the user out of an account. Their new messages do not arrive
     * until the user signs in again. A bridge that was not asked yet since the app started is left out: what is saved may be old.
     */
    fun signedOutNetworks(): Flow<List<String>>
}
