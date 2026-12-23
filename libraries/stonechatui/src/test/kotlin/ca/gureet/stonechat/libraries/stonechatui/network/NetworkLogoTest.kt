/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.libraries.stonechatui.network

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NetworkLogoTest {
    @Test
    fun `a bridge's network id and its bridge info id give the same logo`() {
        // whoami's network_id first, then the protocol.id of a room's bridge info, as the mautrix bridges write them.
        mapOf(
            ("whatsapp" to "whatsapp") to NetworkLogo.WHATSAPP,
            ("instagram" to "instagramgo") to NetworkLogo.INSTAGRAM,
            ("facebook" to "facebookgo") to NetworkLogo.MESSENGER,
            ("signal" to "signal") to NetworkLogo.SIGNAL,
            ("gmessages" to "gmessages") to NetworkLogo.GOOGLE_MESSAGES,
            ("twitter" to "twitter") to NetworkLogo.X,
            ("bluesky" to "bluesky") to NetworkLogo.BLUESKY,
        ).forEach { (ids, logo) ->
            assertThat(NetworkLogo.of(ids.first)).isEqualTo(logo)
            assertThat(NetworkLogo.of(ids.second)).isEqualTo(logo)
        }
    }

    @Test
    fun `a network the app has no logo for keeps the bridge's icon`() {
        assertThat(NetworkLogo.of("slack")).isNull()
        assertThat(NetworkLogo.of("beeper.com/dummy")).isNull()
        // A bridge that never answered is keyed by its host.
        assertThat(NetworkLogo.of("whatsapp.example.org")).isNull()
        assertThat(NetworkLogo.of("")).isNull()
    }

    @Test
    fun `every shipped logo can be reached`() {
        val reachable = listOf(
            "bluesky",
            "discord",
            "googlechat",
            "gmessages",
            "imessage",
            "instagram",
            "facebook",
            "signal",
            "telegram",
            "whatsapp",
            "twitter",
        ).map { NetworkLogo.of(it) }
        assertThat(reachable).containsExactlyElementsIn(NetworkLogo.entries)
    }
}
