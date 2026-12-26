/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.botchat

import ca.gureet.stonechat.features.networks.impl.client.AccessTokenProvider
import ca.gureet.stonechat.features.networks.impl.http.awaitAnswer
import ca.gureet.stonechat.features.networks.impl.origin.isAllowedBase
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber

private const val TAG = "StonechatBridges"

/**
 * Asks whether a user of the homeserver has published device keys. A bridge gives its bot a device only when it is set
 * up for end-to-bridge encryption, so this tells whether the bot can read an encrypted chat.
 */
internal fun interface DeviceKeysReader {
    /** Null when the homeserver could not be asked. */
    suspend fun hasDeviceKeys(userId: UserId): Boolean?
}

/**
 * [DeviceKeysReader] over `POST /_matrix/client/v3/keys/query` on the user's own homeserver. Set up like
 * [ca.gureet.stonechat.features.networks.impl.origin.HomeserverStateClient]: [httpClient] comes from
 * `createBridgeHttpClient` (no logging interceptor, no redirects) and `https` only, unless [allowCleartext].
 */
internal class HomeserverDeviceKeysReader(
    homeserverUrl: String?,
    private val tokens: AccessTokenProvider,
    private val httpClient: OkHttpClient,
    allowCleartext: Boolean,
) : DeviceKeysReader {
    private val baseUrl: HttpUrl? = homeserverUrl?.toHttpUrlOrNull()?.takeIf { isAllowedBase(it, allowCleartext) }

    override suspend fun hasDeviceKeys(userId: UserId): Boolean? {
        val base = baseUrl ?: return null
        return try {
            val token = tokens.accessToken()
            if (token.isNullOrBlank()) return null
            // An empty list asks for all the user's devices.
            val body = buildJsonObject { putJsonObject("device_keys") { put(userId.value, JsonArray(emptyList())) } }
            val request = Request.Builder()
                .url(base.newBuilder().addPathSegments("_matrix/client/v3/keys/query").build())
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("Authorization", "Bearer $token")
                .build()
            val answer = httpClient.newCall(request).awaitAnswer()
            val users = if (answer.code == 200) {
                (Json.parseToJsonElement(answer.body) as? JsonObject)?.get("device_keys") as? JsonObject
            } else {
                Timber.tag(TAG).w("device keys: HTTP ${answer.code}")
                null
            }
            users?.let { (it[userId.value] as? JsonObject)?.isNotEmpty() == true }
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            // Never the message: it could hold the token.
            Timber.tag(TAG).w("device keys: not read (${e.javaClass.simpleName})")
            null
        }
    }
}
