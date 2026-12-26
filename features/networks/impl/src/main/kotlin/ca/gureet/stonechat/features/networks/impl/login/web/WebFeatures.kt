/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

/**
 * M15: what the installed web view can do (brief, decision 6). Asked with `WebViewFeature.isFeatureSupported` on the
 * phone; [ALL] in tests and previews.
 */
internal data class WebFeatures(
    /** `WEB_MESSAGE_LISTENER`: needed for local storage and `extract_js`. */
    val webMessageListener: Boolean,
    /** `DOCUMENT_START_SCRIPT`: needed for `init_js`. */
    val documentStartScript: Boolean,
    /** `MULTI_PROFILE`: the login runs in its own profile; without it, all web view data is wiped before and after. */
    val multiProfile: Boolean,
) {
    companion object {
        val ALL = WebFeatures(webMessageListener = true, documentStartScript = true, multiProfile = true)
        val NONE = WebFeatures(webMessageListener = false, documentStartScript = false, multiProfile = false)
    }
}
