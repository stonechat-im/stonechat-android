/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

/** Test tags used by the smoke flows. */
object NetworkLoginTestTags {
    const val QR_CODE = "stonechat-login-qr"
    const val CODE = "stonechat-login-code"
    const val CONNECTED = "stonechat-login-connected"

    // M12.
    const val FORM = "stonechat-login-form"
    const val SUBMIT = "stonechat-login-submit"
    const val BACK = "stonechat-login-back"
    const val FAILED = "stonechat-login-failed"
    const val TRY_AGAIN = "stonechat-login-try-again"

    fun field(id: String) = "stonechat-login-field-$id"
}
