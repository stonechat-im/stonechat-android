/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.libraries.stonechatui.network

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import ca.gureet.stonechat.libraries.stonechatui.R
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType

/**
 * The network logos the app ships.
 *
 * A bridge names its network's icon as an `mxc://` URL, and the mautrix bridges' icons live on another server. A
 * homeserver with federation off cannot fetch them, so for these networks the app draws its own copy and never asks.
 */
enum class NetworkLogo(@DrawableRes val drawableRes: Int) {
    BLUESKY(R.drawable.stonechat_network_bluesky),
    DISCORD(R.drawable.stonechat_network_discord),
    GOOGLE_CHAT(R.drawable.stonechat_network_google_chat),
    GOOGLE_MESSAGES(R.drawable.stonechat_network_google_messages),
    IMESSAGE(R.drawable.stonechat_network_imessage),
    INSTAGRAM(R.drawable.stonechat_network_instagram),
    MESSENGER(R.drawable.stonechat_network_messenger),
    SIGNAL(R.drawable.stonechat_network_signal),
    TELEGRAM(R.drawable.stonechat_network_telegram),
    WHATSAPP(R.drawable.stonechat_network_whatsapp),
    X(R.drawable.stonechat_network_x),
    ;

    companion object {
        /**
         * The logo of a network, or null when the app ships none. [networkId] is either the bridge's `network_id` or the
         * `protocol.id` of a room's bridge info, which for some bridges is their own type (`instagramgo`, `discordgo`).
         */
        fun of(networkId: String): NetworkLogo? = when (networkId) {
            "bluesky" -> BLUESKY
            "discord", "discordgo" -> DISCORD
            "googlechat" -> GOOGLE_CHAT
            "gmessages" -> GOOGLE_MESSAGES
            "imessage", "imessagego" -> IMESSAGE
            "instagram", "instagramgo" -> INSTAGRAM
            // mautrix-meta calls Messenger "facebook".
            "facebook", "facebookgo", "messenger" -> MESSENGER
            "signal" -> SIGNAL
            "telegram" -> TELEGRAM
            "whatsapp" -> WHATSAPP
            "twitter" -> X
            else -> null
        }
    }
}

/** [logo] as a circle that fills the size [modifier] gives it. The caller says the network's name. */
@Composable
fun NetworkLogoImage(
    logo: NetworkLogo,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(logo.drawableRes),
        contentDescription = null,
        modifier = modifier.clip(CircleShape),
    )
}

/**
 * A network's round picture at [size]: the shipped logo, else the bridge's icon ([iconMxcUrl]), else the first letter of
 * [name]. Every screen that lists networks draws them with this.
 */
@Composable
fun NetworkAvatar(
    networkId: String,
    name: String,
    iconMxcUrl: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val logo = NetworkLogo.of(networkId)
    if (logo != null) {
        NetworkLogoImage(logo = logo, modifier = modifier.size(size))
    } else {
        Avatar(
            avatarData = AvatarData(id = networkId, name = name, url = iconMxcUrl, size = AvatarSize.RoomListItem),
            avatarType = AvatarType.User,
            modifier = modifier,
            forcedAvatarSize = size,
        )
    }
}
