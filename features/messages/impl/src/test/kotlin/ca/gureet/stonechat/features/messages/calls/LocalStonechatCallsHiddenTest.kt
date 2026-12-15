/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package ca.gureet.stonechat.features.messages.calls

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineRoomInfo
import io.element.android.features.messages.impl.timeline.components.ActiveCallTimelineItemView
import io.element.android.features.messages.impl.timeline.model.event.RtcNotificationState
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRtcNotificationContent
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.ui.messages.ProvideRoomMemberProfiles
import io.element.android.libraries.previewutils.room.aRoomMemberList
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test

/** Neon audit M13-7: the timeline's Join button is there for Element's views, and gone where Stonechat hides calls. */
class LocalStonechatCallsHiddenTest : RobolectricTest() {
    @Test
    fun `the Join button shows by default`() = runAndroidComposeUiTest<ComponentActivity> {
        setCallItem(hidden = false)
        onNodeWithText(activity!!.getString(CommonStrings.action_join)).assertExists()
    }

    @Test
    fun `the Join button is gone where calls are hidden`() = runAndroidComposeUiTest<ComponentActivity> {
        setCallItem(hidden = true)
        onNodeWithText(activity!!.getString(CommonStrings.action_join)).assertDoesNotExist()
    }
}

private fun AndroidComposeUiTest<ComponentActivity>.setCallItem(hidden: Boolean) {
    // No start time: the item's duration text would tick forever.
    val state = RtcNotificationState.Active(
        joinedMemberIds = emptyList(),
        isJoined = false,
        callStartTsMillis = null,
        callIntent = CallIntent.AUDIO,
    )
    setSafeContent {
        ProvideRoomMemberProfiles(members = aRoomMemberList()) {
            CompositionLocalProvider(LocalStonechatCallsHidden provides hidden) {
                ActiveCallTimelineItemView(
                    timelineRoomInfo = aTimelineRoomInfo(isDm = false),
                    event = aTimelineItemEvent(content = TimelineItemRtcNotificationContent(CallIntent.AUDIO, state)),
                    state = state,
                    isLastOutgoingMessage = false,
                    onLongClick = {},
                    onReadReceiptsClick = {},
                    onJoinCallClick = {},
                )
            }
        }
    }
}
