/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.call

import ca.gureet.stonechat.core.StonechatHidden
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.call.api.CallData
import io.element.android.features.call.api.ElementCallEntryPoint
import io.element.android.features.call.impl.DefaultElementCallEntryPoint
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import timber.log.Timber

/**
 * Neon audit M13-7: Element Call is hidden in Stonechat (there is no call server), so nothing may start it. Element's own entry
 * point takes its place in the app: an incoming call shows no ringing screen over the lock screen, and nothing starts a call.
 * Element's [DefaultElementCallEntryPoint] stays as it is, with its tests.
 *
 * The call button, the call row in room details and the user profile are already gone (the enterprise service says Element Call is
 * not available); the timeline's Join button is hidden by [ca.gureet.stonechat.features.messages.calls.LocalStonechatCallsHidden].
 * Set [StonechatHidden.ELEMENT_CALL] to false and delete this class to bring calls back.
 */
@ContributesBinding(AppScope::class, replaces = [DefaultElementCallEntryPoint::class])
class StonechatElementCallEntryPoint : ElementCallEntryPoint {
    override fun startCall(callData: CallData) {
        Timber.i("Calls are hidden in Stonechat: not starting a call in %s", callData.roomId)
    }

    override suspend fun handleIncomingCall(
        callData: CallData,
        eventId: EventId,
        senderId: UserId,
        roomName: String?,
        senderName: String?,
        avatarUrl: String?,
        timestamp: Long,
        expirationTimestamp: Long,
        notificationChannelId: String,
        textContent: String?,
    ) {
        Timber.i("Calls are hidden in Stonechat: ignoring an incoming call in %s", callData.roomId)
    }
}
