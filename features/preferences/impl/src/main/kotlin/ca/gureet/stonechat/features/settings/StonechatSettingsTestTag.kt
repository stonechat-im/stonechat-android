/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.settings

/** Test tags of the Settings root, seen by UI Automator and Maestro as resource IDs. */
object StonechatSettingsTestTag {
    const val NETWORKS = "stonechat-settings-networks"
    const val NOTIFICATIONS = "stonechat-settings-notifications"

    /** M13a's tag, kept so its smoke flows still find the row. */
    const val APPEARANCE = "stonechat-settings-appearance"
    const val MESSAGE_TEXT_SIZE = "stonechat-settings-message-text-size"
    const val MEDIA = "stonechat-settings-media"
    const val PRIVACY = "stonechat-settings-privacy"
    const val ABOUT = "stonechat-settings-about"
    const val DEVELOPER = "stonechat-settings-developer"
    const val SIGN_OUT = "stonechat-settings-sign-out"
    const val VERSION = "stonechat-settings-version"
}
