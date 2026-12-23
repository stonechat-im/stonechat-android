/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networklogos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.libraries.stonechatui.network.NetworkLogo
import ca.gureet.stonechat.libraries.stonechatui.network.NetworkLogoImage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight

/** Every logo the app ships, at the sizes of the picker's tiles and of the badge on a chat row. */
@PreviewsDayNight
@Composable
internal fun NetworkLogosPreview() = ElementPreview {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        listOf(56.dp, 18.dp).forEach { size ->
            NetworkLogo.entries.chunked(4).forEach { logos ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    logos.forEach { logo ->
                        NetworkLogoImage(logo = logo, modifier = Modifier.size(size))
                    }
                }
            }
        }
    }
}
