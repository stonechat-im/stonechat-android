/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import android.Manifest
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.permissions.api.PermissionsState
import org.junit.Test

class PushSetupPermissionTest {
    private fun state(
        granted: Boolean = false,
        shouldShowRationale: Boolean = false,
        alreadyAsked: Boolean = false,
        alreadyDenied: Boolean = false,
    ) = PermissionsState(
        permission = Manifest.permission.POST_NOTIFICATIONS,
        permissionGranted = granted,
        shouldShowRationale = shouldShowRationale,
        showDialog = false,
        permissionAlreadyAsked = alreadyAsked,
        permissionAlreadyDenied = alreadyDenied,
        eventSink = {},
    )

    @Test
    fun `a permission never asked for is requested`() {
        assertThat(state().needsSystemSettings()).isFalse()
    }

    @Test
    fun `a permission denied once, with a rationale to show, is requested again`() {
        assertThat(state(alreadyAsked = true, shouldShowRationale = true).needsSystemSettings()).isFalse()
    }

    @Test
    fun `a permission Element noted as denied needs the system settings`() {
        assertThat(state(alreadyAsked = true, alreadyDenied = true).needsSystemSettings()).isTrue()
    }

    @Test
    fun `a permission asked for that Android will not ask for again needs the system settings`() {
        // Neon audit M14-5: allowed once, later turned off in Android's settings, so there is no rationale and no dialog.
        assertThat(state(alreadyAsked = true, shouldShowRationale = false).needsSystemSettings()).isTrue()
    }

    @Test
    fun `a permission that is granted needs nothing`() {
        assertThat(state(granted = true, alreadyAsked = true, alreadyDenied = true).needsSystemSettings()).isFalse()
    }
}
