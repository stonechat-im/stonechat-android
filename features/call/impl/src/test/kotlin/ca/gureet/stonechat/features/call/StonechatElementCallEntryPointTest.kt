/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.call

import io.element.android.features.call.api.CallData
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Neon audit M13-7. The entry point has no dependency that could start a call or ring, so these only check that it takes both calls. */
class StonechatElementCallEntryPointTest {
    private val callData = CallData(sessionId = A_SESSION_ID, roomId = A_ROOM_ID, isAudioCall = false)

    @Test
    fun `starting a call does nothing`() {
        StonechatElementCallEntryPoint().startCall(callData)
    }

    @Test
    fun `an incoming call is ignored`() = runTest {
        StonechatElementCallEntryPoint().handleIncomingCall(
            callData = callData,
            eventId = AN_EVENT_ID,
            senderId = A_USER_ID,
            roomName = null,
            senderName = null,
            avatarUrl = null,
            timestamp = 0L,
            expirationTimestamp = 1L,
            notificationChannelId = "channel",
            textContent = null,
        )
    }
}
