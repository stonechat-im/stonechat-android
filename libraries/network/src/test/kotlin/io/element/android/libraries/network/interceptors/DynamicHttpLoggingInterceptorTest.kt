/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.network.interceptors

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.tracing.LogLevel
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.After
import org.junit.Before
import org.junit.Test
import timber.log.Timber
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * STONECHAT (M14 Neon audit M14-1): the secret of a push gateway request must not reach the log, whatever else the app is doing
 * at the same moment.
 */
class DynamicHttpLoggingInterceptorTest {
    private val logged = CopyOnWriteArrayList<String>()
    private val tree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            logged += message
        }
    }

    @Before
    fun setUp() {
        Timber.plant(tree)
    }

    @After
    fun tearDown() {
        Timber.uproot(tree)
    }

    private fun client(logLevel: LogLevel): OkHttpClient {
        val interceptor = DynamicHttpLoggingInterceptor(
            appPreferencesStore = InMemoryAppPreferencesStore(logLevel = logLevel),
            loggingInterceptor = HttpLoggingInterceptor(FormattedJsonHttpLogger(HttpLoggingInterceptor.Level.BODY)),
        )
        // The end of the chain answers at once. The answer of a push gateway request holds a secret too.
        val server = Interceptor { chain ->
            val answer = if (chain.request().url.encodedPath.endsWith("/_matrix/push/v1/notify")) ANSWER_SECRET else ORDINARY_ANSWER
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("answer $answer".toResponseBody("text/plain".toMediaType()))
                .build()
        }
        return OkHttpClient.Builder().addInterceptor(interceptor).addInterceptor(server).build()
    }

    private fun OkHttpClient.post(url: String, body: String) {
        val request = Request.Builder().url(url).post(body.toRequestBody("text/plain".toMediaType())).build()
        newCall(request).execute().use { it.body.string() }
    }

    private fun logText() = logged.joinToString("\n")

    @Test
    fun `an ordinary request logs its body and its answer at debug level`() {
        client(LogLevel.DEBUG).post("https://example.org/_matrix/client/v3/sync", "request $REQUEST_SECRET")
        assertThat(logText()).contains(REQUEST_SECRET)
        assertThat(logText()).contains(ORDINARY_ANSWER)
    }

    @Test
    fun `a push gateway request logs headers only`() {
        client(LogLevel.DEBUG).post("https://ntfy.example.org/_matrix/push/v1/notify", "request $REQUEST_SECRET")
        assertThat(logText()).contains("/_matrix/push/v1/notify")
        assertThat(logText()).doesNotContain(REQUEST_SECRET)
        assertThat(logText()).doesNotContain(ANSWER_SECRET)
    }

    @Test
    fun `a request with a binary body logs headers only`() {
        val request = Request.Builder()
            .url("https://example.org/upload")
            // Element reads the header, not the body's own type, as the sign of a binary body.
            .header("Content-Type", "application/octet-stream")
            .post("request $REQUEST_SECRET".toRequestBody("application/octet-stream".toMediaType()))
            .build()
        client(LogLevel.DEBUG).newCall(request).execute().use { it.body.string() }
        assertThat(logText()).doesNotContain(REQUEST_SECRET)
    }

    @Test
    fun `nothing is logged below the debug level`() {
        client(LogLevel.INFO).post("https://example.org/_matrix/client/v3/sync", "request $REQUEST_SECRET")
        assertThat(logged).isEmpty()
    }

    @Test
    fun `push gateway requests never log their body while other requests run on other threads`() {
        val client = client(LogLevel.DEBUG)
        val executor = Executors.newFixedThreadPool(8)
        val done = CountDownLatch(REQUESTS * 2)
        repeat(REQUESTS) {
            executor.execute {
                client.post("https://example.org/_matrix/client/v3/sync", "request ordinary")
                done.countDown()
            }
            executor.execute {
                client.post("https://ntfy.example.org/_matrix/push/v1/notify", "request $REQUEST_SECRET")
                done.countDown()
            }
        }
        assertThat(done.await(60, TimeUnit.SECONDS)).isTrue()
        executor.shutdown()
        assertThat(logText()).doesNotContain(REQUEST_SECRET)
        assertThat(logText()).doesNotContain(ANSWER_SECRET)
    }

    private companion object {
        const val REQUEST_SECRET = "topic-of-the-request"
        const val ANSWER_SECRET = "topic-of-the-answer"
        const val ORDINARY_ANSWER = "ordinary-answer"
        const val REQUESTS = 200
    }
}
