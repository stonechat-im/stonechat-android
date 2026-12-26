/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * As [edit], but the change runs on a background thread, not on the caller's.
 *
 * A DataStore makes its changes one after another, each on the thread that asked for it. When that is the main thread, and
 * something blocks the main thread until a later change to the same file is done, both wait for ever.
 *
 * It froze the app right after the first sign-in: Element saves the server's name in the moment in which it creates the
 * notification channels, and that (`DefaultNotificationChannels`) blocks the main thread on a change to the same file.
 */
internal suspend fun DataStore<Preferences>.editInBackground(transform: suspend (MutablePreferences) -> Unit): Preferences =
    withContext(Dispatchers.IO) { edit(transform) }
