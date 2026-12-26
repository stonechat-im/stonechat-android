/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package ca.gureet.stonechat.features.networks.impl.newchat

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EnsureNeverCalledWithParam
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class NewChatViewTest : RobolectricTest() {
    @Test
    fun `the wait for the bridge can be cancelled`() = runAndroidComposeUiTest {
        val events = EventsRecorder<NewChatEvent>()
        setContent {
            NewChatView(
                state = aNewChatState(startAction = AsyncAction.Loading, eventSink = events),
                onBackClick = EnsureNeverCalled(),
                onMatrixClick = EnsureNeverCalled(),
                onRoomReady = EnsureNeverCalledWithParam(),
                onNothingToOffer = EnsureNeverCalled(),
            )
        }
        clickOn(CommonStrings.action_cancel, inDialog = true)
        events.assertSingle(NewChatEvent.CancelStart)
    }
}
