/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.shields

import app.cash.turbine.test
import ca.gureet.stonechat.features.networks.test.FakeRoomOrigins
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.fixtures.aMessageEvent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.TimelineItemDebugInfo
import io.element.android.libraries.matrix.api.timeline.item.event.MessageShield
import io.element.android.libraries.matrix.api.timeline.item.event.MessageShieldProvider
import io.element.android.libraries.matrix.api.timeline.item.event.TimelineItemDebugInfoProvider
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Robolectric for Android's JSON classes. */
class BridgeShieldsTest : RobolectricTest() {
    private val me = UserId("@me:example.org")
    private val bot = UserId("@whatsappbot:example.org")
    private val ghost = UserId("@whatsapp_15550100:example.org")
    private val friend = UserId("@friend:example.org")
    private val mismatch = MessageShield.MismatchedSender(isCritical = true)

    private fun explained(sender: UserId, bots: Set<UserId> = setOf(bot), doublePuppeted: Boolean = false) =
        isSentThroughBridge(sender, me, bots) { doublePuppeted }

    @Test
    fun `a ghost of the room's bridge is explained`() {
        assertThat(explained(ghost)).isTrue()
        assertThat(explained(UserId("@whatsapp_lid-123:example.org"))).isTrue()
    }

    @Test
    fun `other senders keep the warning`() {
        // A real person in the bridged room.
        assertThat(explained(friend)).isFalse()
        assertThat(explained(friend, doublePuppeted = true)).isFalse()
        // Another server can name its users anything.
        assertThat(explained(UserId("@whatsapp_15550100:other.example"))).isFalse()
        // The ghost of a bridge this room is not on.
        assertThat(explained(UserId("@telegram_1:example.org"))).isFalse()
        // The bot itself encrypts with its own keys, so a mismatch there is not explained.
        assertThat(explained(bot)).isFalse()
    }

    @Test
    fun `without a bridge on the user's own server nothing is explained`() {
        assertThat(explained(ghost, bots = emptySet())).isFalse()
        assertThat(explained(UserId("@whatsapp_1:other.example"), bots = setOf(UserId("@whatsappbot:other.example")))).isFalse()
        assertThat(explained(me, bots = emptySet(), doublePuppeted = true)).isFalse()
    }

    @Test
    fun `a bot named another way explains no ghost`() {
        assertThat(explained(ghost, bots = setOf(UserId("@wa:example.org")))).isFalse()
        assertThat(explained(UserId("@_x:example.org"), bots = setOf(UserId("@bot:example.org")))).isFalse()
    }

    @Test
    fun `the user's own message is explained only when a bridge sent it as them`() {
        assertThat(explained(me, doublePuppeted = true)).isTrue()
        assertThat(explained(me, doublePuppeted = false)).isFalse()
    }

    @Test
    fun `the double puppet mark is read from the content only`() {
        assertThat(hasDoublePuppetMark("""{"content":{"body":"hi","fi.mau.double_puppet_source":"mautrix-whatsapp"}}""")).isTrue()
        assertThat(hasDoublePuppetMark("""{"content":{"body":"fi.mau.double_puppet_source"}}""")).isFalse()
        assertThat(hasDoublePuppetMark("""{"fi.mau.double_puppet_source":"x","content":{}}""")).isFalse()
        assertThat(hasDoublePuppetMark("not json")).isFalse()
        assertThat(hasDoublePuppetMark(null)).isFalse()
    }

    private fun event(
        id: String,
        sender: UserId,
        shield: MessageShield,
        originalJson: String? = null,
    ): TimelineItem.Event = aMessageEvent(
        eventId = EventId(id),
        isMine = sender == me,
        messageShieldProvider = MessageShieldProvider { shield },
        debugInfoProvider = TimelineItemDebugInfoProvider { TimelineItemDebugInfo("", originalJson, null) },
    ).copy(senderId = sender)

    private fun shieldsOf(items: ImmutableList<TimelineItem>) = items.map { (it as TimelineItem.Event).messageShield?.shield }

    private fun shields(origins: FakeRoomOrigins) = BridgeShields(FakeJoinedRoom(baseRoom = FakeBaseRoom(sessionId = me)), origins)

    @Test
    fun `only the explained warnings are removed`() = runTest {
        val items = persistentListOf<TimelineItem>(
            event("\$ghost", ghost, mismatch),
            event("\$ghostOther", ghost, MessageShield.UnknownDevice(isCritical = true)),
            event("\$friend", friend, mismatch),
            event("\$mine", me, mismatch, """{"content":{"fi.mau.double_puppet_source":"mautrix-whatsapp"}}"""),
            event("\$mineOther", me, mismatch, """{"content":{}}"""),
        )
        val origins = FakeRoomOrigins(bridgeBots = mapOf(A_ROOM_ID to setOf(bot)))
        shields(origins).apply(MutableStateFlow(items)).test {
            assertThat(shieldsOf(awaitItem()))
                .containsExactly(null, MessageShield.UnknownDevice(isCritical = true), mismatch, null, mismatch)
                .inOrder()
        }
        assertThat(origins.resolveCalls).isEmpty()
    }

    @Test
    fun `an unknown room is asked about once, and the warning goes when the bridge is found`() = runTest {
        val items = MutableStateFlow<ImmutableList<TimelineItem>>(persistentListOf(event("\$ghost", ghost, mismatch)))
        val origins = FakeRoomOrigins()
        shields(origins).apply(items).test {
            assertThat(shieldsOf(awaitItem())).containsExactly(mismatch)
            items.value = persistentListOf(event("\$second", ghost, mismatch))
            assertThat(shieldsOf(awaitItem())).containsExactly(mismatch)
            assertThat(origins.resolveCalls).containsExactly(listOf(A_ROOM_ID))
            origins.bridgeBots.value = mapOf(A_ROOM_ID to setOf(bot))
            assertThat(shieldsOf(awaitItem())).containsExactly(null)
        }
    }
}
