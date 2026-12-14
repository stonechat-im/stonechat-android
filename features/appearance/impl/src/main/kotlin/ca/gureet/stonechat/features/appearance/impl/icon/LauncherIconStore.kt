/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.icon

import android.content.Context
import ca.gureet.stonechat.features.appearance.impl.icon.LauncherIconStore.Companion.PREFERENCES_NAME
import timber.log.Timber

/**
 * M13a: the stored launcher icon choice, one string in a small SharedPreferences file ([PREFERENCES_NAME]). It is read synchronously
 * at start (by [LauncherIconInitializer]), which a DataStore cannot do without blocking.
 */
class LauncherIconStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun get(): LauncherIcon = LauncherIcon.fromName(preferences.getString(KEY_ICON, null))

    /**
     * Written before the aliases change, and written to disk at once (Neon audit M13-9): `apply()` writes in the background, and
     * switching the launcher alias can end the process, so the next start would find the old choice and undo the switch.
     */
    fun set(icon: LauncherIcon) {
        if (!preferences.edit().putString(KEY_ICON, icon.name).commit()) {
            Timber.w("The launcher icon choice could not be stored")
        }
    }

    companion object {
        const val PREFERENCES_NAME = "stonechat_appearance"
        const val KEY_ICON = "launcher_icon"
    }
}
