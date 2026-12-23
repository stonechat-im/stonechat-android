/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.rig

import ca.gureet.stonechat.features.networks.impl.botchat.HomeserverDeviceKeysReader
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.ProvisioningClient
import ca.gureet.stonechat.features.networks.impl.discovery.BridgeDiscovery
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import ca.gureet.stonechat.features.networks.impl.http.deriveBridgeHttpClient
import ca.gureet.stonechat.features.networks.impl.http.deriveWaitHttpClient
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

/**
 * What "Message the bot" relies on, checked against the rig bridge: a direct chat the user starts with the bot becomes
 * the management room whoami reports, commands work there without the prefix, and a later chat does not replace it.
 * The rooms are made over the client-server API, standing in for the SDK, and so are not encrypted: the encrypted chat is
 * the emulator smoke test's. Here the bot's device keys are read, which decide it. Without the rig's environment it skips itself.
 */
class BotChatBridgeRigTest {
    private val env = System.getenv()
    private val homeserver get() = env.getValue("RIG_HOMESERVER").trimEnd('/')
    private val user get() = UserId(env.getValue("RIG_FRESH_USER_ID"))
    private val token get() = env.getValue("RIG_FRESH_USER_TOKEN")

    private val http = OkHttpClient()

    @Test
    fun `a chat started with the bot is the management room, and stays it`() = runBlocking {
        assumeTrue("rig environment not set", listOf("RIG_HOMESERVER", "RIG_FRESH_USER_ID", "RIG_FRESH_USER_TOKEN").all { !env[it].isNullOrBlank() })
        withContext(Dispatchers.IO) {
            val discovered = DiscoveredBridges()
            val bridgeHttp = deriveBridgeHttpClient(http, keepInterceptor = { false })
            val found = BridgeDiscovery(bridgeHttp, allowCleartext = true, discovered = discovered).discover(serverName = null, homeserverUrl = homeserver)
            val bridge = (found as DiscoveryResult.Found).bridgeUrls.single()
            val client = ProvisioningClient(
                userId = user,
                tokens = { token },
                httpClient = bridgeHttp,
                waitHttpClient = deriveWaitHttpClient(bridgeHttp, waitSeconds = 60),
                allowCleartext = true,
                isDiscovered = discovered::contains,
            )
            suspend fun whoami() = (client.whoami(bridge) as BridgeResult.Success).value
            val before = whoami()
            val bot = before.botUserId!!

            val keys = HomeserverDeviceKeysReader(homeserver, { token }, bridgeHttp, allowCleartext = true)
            assertThat(keys.hasDeviceKeys(UserId(bot))).isTrue()
            // A user who never published keys, standing in for the bot of a bridge without encryption.
            assertThat(keys.hasDeviceKeys(user)).isFalse()

            val room = before.managementRoomId ?: startChat(bot).also { room ->
                waitUntil("whoami names the new chat as the management room") { whoami().managementRoomId == room }
                waitUntil("the bot says it marked the room") { botMessages(room, bot).any { "marked as your management room" in it } }
            }
            waitUntil("the bot is in the chat") { bot in joinedMembers(room) }

            send(room, "help")
            waitUntil("the bot answers a command sent without the prefix") {
                botMessages(room, bot).any { "This is your management room" in it }
            }

            val second = startChat(bot)
            waitUntil("the bot greets the second chat") { botMessages(second, bot).isNotEmpty() }
            assertThat(botMessages(second, bot).none { "marked as your management room" in it }).isTrue()
            assertThat(whoami().managementRoomId).isEqualTo(room)
            println("RIG: bot chat: the first chat is the management room, a command works without the prefix, a second chat does not replace it")
        }
    }

    /** A direct chat as the app makes it for a bot without keys: not encrypted, the bot invited. */
    private fun startChat(bot: String): String {
        val body = buildJsonObject {
            put("preset", "trusted_private_chat")
            put("is_direct", true)
            putJsonArray("invite") { add(bot) }
            putJsonArray("initial_state") {
                addJsonObject {
                    put("type", "m.room.history_visibility")
                    put("state_key", "")
                    putJsonObject("content") { put("history_visibility", "invited") }
                }
            }
        }
        return call("POST", listOf("createRoom"), body).getValue("room_id").jsonPrimitive.content
    }

    private fun send(roomId: String, text: String) {
        val content = buildJsonObject {
            put("msgtype", "m.text")
            put("body", text)
        }
        call("PUT", listOf("rooms", roomId, "send", "m.room.message", UUID.randomUUID().toString()), content)
    }

    private fun joinedMembers(roomId: String): Set<String> =
        call("GET", listOf("rooms", roomId, "joined_members")).getValue("joined").jsonObject.keys

    private fun botMessages(roomId: String, bot: String): List<String> =
        call("GET", listOf("rooms", roomId, "messages"), query = "dir" to "b").getValue("chunk").jsonArray
            .map { it.jsonObject }
            .filter { it["type"]?.jsonPrimitive?.content == "m.room.message" && it["sender"]?.jsonPrimitive?.content == bot }
            .mapNotNull { it["content"]?.jsonObject?.get("body")?.jsonPrimitive?.content }

    private fun call(method: String, path: List<String>, body: JsonObject? = null, query: Pair<String, String>? = null): JsonObject {
        val url = "$homeserver/_matrix/client/v3".toHttpUrl().newBuilder().apply {
            path.forEach { addPathSegment(it) }
            query?.let { addQueryParameter(it.first, it.second) }
        }.build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .method(method, body?.toString()?.toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(request).execute().use { response ->
            assertWithMessage("$method ${url.encodedPath}").that(response.code).isEqualTo(200)
            Json.parseToJsonElement(response.body.string()).jsonObject
        }
    }

    private suspend fun waitUntil(what: String, check: suspend () -> Boolean) {
        repeat(60) {
            if (check()) return
            delay(500)
        }
        assertWithMessage("timed out: $what").fail()
    }
}
