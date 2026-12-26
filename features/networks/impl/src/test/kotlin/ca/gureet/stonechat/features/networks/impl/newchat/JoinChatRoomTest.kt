/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.newchat

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aRoomInfo
import kotlinx.coroutines.test.runTest
import org.junit.Test

class JoinChatRoomTest {
    private var joins = 0

    @Test
    fun `a chat the user is in is not joined again`() = runTest {
        val client = FakeMatrixClient()
        client.getRoomInfoLambda = { Result.success(aRoomInfo(currentUserMembership = CurrentUserMembership.JOINED)) }
        client.joinRoomLambda = {
            joins++
            Result.success(null)
        }
        assertThat(joinChatRoom(client, A_DM_ROOM)).isTrue()
        assertThat(joins).isEqualTo(0)
    }

    @Test
    fun `an invite that is slow to arrive is tried again`() = runTest {
        val client = FakeMatrixClient()
        client.joinRoomLambda = {
            joins++
            if (joins < 3) Result.failure(IllegalStateException("not invited yet")) else Result.success(null)
        }
        assertThat(joinChatRoom(client, A_DM_ROOM)).isTrue()
        assertThat(joins).isEqualTo(3)
    }

    @Test
    fun `it gives up after four tries`() = runTest {
        val client = FakeMatrixClient()
        client.joinRoomLambda = {
            joins++
            Result.failure(IllegalStateException("not invited"))
        }
        assertThat(joinChatRoom(client, A_DM_ROOM)).isFalse()
        assertThat(joins).isEqualTo(4)
    }
}
