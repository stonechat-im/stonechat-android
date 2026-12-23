/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.sdk

import ca.gureet.stonechat.features.networks.impl.client.AccessTokenProvider
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.sessionstorage.api.SessionStore

/** Reads the session's access token from [SessionStore] for every call, because it can rotate. */
internal class SessionStoreAccessTokenProvider(
    private val sessionStore: SessionStore,
    private val sessionId: SessionId,
) : AccessTokenProvider {
    override suspend fun accessToken(): String? = sessionStore.getSession(sessionId.value)?.accessToken
}
