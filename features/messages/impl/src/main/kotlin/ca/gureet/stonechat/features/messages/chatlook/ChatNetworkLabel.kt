/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.chatlook

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import io.element.android.features.messages.impl.R

/**
 * What the chat screen says about the chat's network: under the chat name ("WhatsApp · 4 people") and in the composer
 * hint ("Message on WhatsApp"). [peopleCount] is null when the chat is a direct chat or has nobody else in it.
 */
data class ChatNetworkLabel(
    val networkName: String,
    val peopleCount: Int?,
)

/** Audit A01-23: the longest network name the chat screen shows. */
internal const val NETWORK_NAME_MAX_LENGTH = 64

/**
 * A network's name as the chat screen shows it. A bridge's own `whoami` name reaches the chat's header, hint and sheet, so
 * it is made safe here: any run of white space (a new line, a tab) is one space, and control, format (a text direction
 * override, a zero width mark), private use and lone surrogate characters are dropped. The result is trimmed and cut to
 * [NETWORK_NAME_MAX_LENGTH] characters, never in the middle of an emoji. Empty when nothing is left.
 */
internal fun cleanNetworkName(raw: String?): String {
    if (raw == null) return ""
    val out = StringBuilder()
    var pendingSpace = false
    var count = 0
    var index = 0
    while (index < raw.length && count < NETWORK_NAME_MAX_LENGTH) {
        val codePoint = raw.codePointAt(index)
        index += Character.charCount(codePoint)
        if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
            pendingSpace = out.isNotEmpty()
        } else if (!isDropped(codePoint)) {
            if (pendingSpace) {
                out.append(' ')
                count++
                pendingSpace = false
            }
            if (count < NETWORK_NAME_MAX_LENGTH) {
                out.appendCodePoint(codePoint)
                count++
            }
        }
    }
    return out.toString()
}

private fun isDropped(codePoint: Int): Boolean = when (Character.getType(codePoint)) {
    Character.CONTROL.toInt(),
    Character.FORMAT.toInt(),
    Character.PRIVATE_USE.toInt(),
    Character.SURROGATE.toInt(),
    Character.UNASSIGNED.toInt() -> true
    else -> false
}

/** The label for a chat, or null for a chat outside every network (Element's look stays). */
fun chatNetworkLabel(
    badge: NetworkBadge?,
    isDm: Boolean,
    joinedMembersCount: Long,
): ChatNetworkLabel? {
    val name = cleanNetworkName(badge?.name)
    if (name.isEmpty()) return null
    val people = if (!isDm && joinedMembersCount > 1) joinedMembersCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else null
    return ChatNetworkLabel(networkName = name, peopleCount = people)
}

/** The line under the chat name. */
@Composable
fun ChatNetworkLabel.subtitle(): String {
    val count = peopleCount ?: return networkName
    return pluralStringResource(R.plurals.screen_stonechat_chat_subtitle_people, count, networkName, count)
}

/** The hint of an empty composer. */
@Composable
fun ChatNetworkLabel.composerHint(): String = stringResource(R.string.screen_stonechat_chat_composer_hint, networkName)
