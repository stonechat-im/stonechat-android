/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.shields

import ca.gureet.stonechat.features.networks.api.RoomOrigins
import dev.zacsweers.metro.Inject
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.timeline.item.event.MessageShield
import io.element.android.libraries.matrix.api.timeline.item.event.MessageShieldProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** What a mautrix bridge adds, inside the encrypted content, to a message it sends as the user (double puppeting). */
private const val DOUBLE_PUPPET_KEY = "fi.mau.double_puppet_source"

/**
 * With end-to-bridge encryption a mautrix bridge encrypts every message with its bot's keys: a contact's, sent as that
 * contact's ghost user, and with double puppeting the user's own, sent from the network's app. The SDK marks each one
 * [MessageShield.MismatchedSender]. This removes that one warning where the bridge of this room explains it, and nothing
 * else.
 *
 * The SDK does not say whose keys such a message used, so the rule rests on who is able to send as its sender (see
 * [isSentThroughBridge]). MSC4350 is the protocol's own answer; this app's SDK does not have it yet.
 */
@Inject
class BridgeShields(
    private val room: JoinedRoom,
    private val roomOrigins: RoomOrigins,
) {
    private val asked = AtomicBoolean(false)
    private val doublePuppeted = ConcurrentHashMap<EventId, Boolean>()

    /** [items] without the explained warnings, computed again when the room's bridge becomes known. */
    fun apply(items: Flow<ImmutableList<TimelineItem>>): Flow<ImmutableList<TimelineItem>> {
        val bots = roomOrigins.bridgeBots.map { it[room.roomId].orEmpty() }.distinctUntilChanged()
        return combine(items, bots) { list, found -> withoutExplained(list, found) }
    }

    private fun withoutExplained(items: ImmutableList<TimelineItem>, bots: Set<UserId>): ImmutableList<TimelineItem> {
        if (items.none { it.hasMismatchedSender() }) return items
        if (bots.isEmpty()) {
            // The room may not have been looked at yet (opened from a notification). Ask once: the answer comes through bridgeBots.
            if (asked.compareAndSet(false, true)) roomOrigins.resolve(listOf(room.roomId))
            return items
        }
        return items.map { item ->
            if (item is TimelineItem.Event && item.isExplainedBy(bots)) {
                item.copy(messageShieldProvider = WithoutMismatch(item.messageShieldProvider))
            } else {
                item
            }
        }.toImmutableList()
    }

    private fun TimelineItem.Event.isExplainedBy(bots: Set<UserId>): Boolean =
        hasMismatchedSender() && isSentThroughBridge(senderId, room.sessionId, bots) { isDoublePuppeted() }

    private fun TimelineItem.Event.isDoublePuppeted(): Boolean {
        val id = eventId ?: return false
        // The debug info is costly to build, and only the user's own mismatched messages get here.
        return doublePuppeted.getOrPut(id) { hasDoublePuppetMark(timelineItemDebugInfoProvider().originalJson) }
    }
}

private fun TimelineItem.hasMismatchedSender(): Boolean =
    this is TimelineItem.Event && messageShield?.shield is MessageShield.MismatchedSender

/** A data class, so two copies of the same item are equal and an unchanged row is not drawn again. */
private data class WithoutMismatch(private val shields: MessageShieldProvider) : MessageShieldProvider {
    override fun invoke(strict: Boolean): MessageShield? = shields(strict)?.takeUnless { it is MessageShield.MismatchedSender }
}

/**
 * Whether a message from [sender] can only have been sent through one of [bridgeBots], the bots of this room's bridge.
 *
 * - The bot must be on the user's own server.
 * - A contact: [sender] is one of that bot's ghost users on the same server. The homeserver reserves those names for the
 *   bridge, so no other user and no other server can send as them. The names are mautrix's defaults (`whatsappbot` has
 *   `whatsapp_…`); a bridge configured otherwise keeps its warnings.
 * - The user: the message also says, inside the encrypted content, that a bridge sent it as the user ([isDoublePuppeted]).
 *
 * Anyone else, a real person in a bridged room included, keeps the warning.
 */
internal fun isSentThroughBridge(
    sender: UserId,
    ownUserId: UserId,
    bridgeBots: Set<UserId>,
    isDoublePuppeted: () -> Boolean,
): Boolean {
    val server = ownUserId.domainName ?: return false
    val localBots = bridgeBots.filter { it.domainName == server }
    if (localBots.isEmpty()) return false
    if (sender == ownUserId) return isDoublePuppeted()
    if (sender.domainName != server) return false
    return localBots.any { bot ->
        val prefix = ghostPrefixOf(bot)
        prefix != null && sender.extractedDisplayName.startsWith(prefix)
    }
}

private fun ghostPrefixOf(bot: UserId): String? {
    val name = bot.extractedDisplayName
    if (!name.endsWith("bot") || name == "bot") return null
    return name.removeSuffix("bot") + "_"
}

/** True when [originalJson], the decrypted event, carries [DOUBLE_PUPPET_KEY] in its content. */
internal fun hasDoublePuppetMark(originalJson: String?): Boolean {
    if (originalJson == null) return false
    return try {
        JSONObject(originalJson).optJSONObject("content")?.has(DOUBLE_PUPPET_KEY) == true
    } catch (_: JSONException) {
        false
    }
}
