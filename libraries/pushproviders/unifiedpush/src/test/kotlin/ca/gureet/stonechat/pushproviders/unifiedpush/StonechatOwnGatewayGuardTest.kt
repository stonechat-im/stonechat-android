/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.pushproviders.unifiedpush

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.pushproviders.unifiedpush.FakeDefaultPushGatewayHttpUrlProvider
import io.element.android.libraries.pushproviders.unifiedpush.FakeUnifiedPushStore
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val SECRET = "aSecret"
private const val PUBLIC_GATEWAY = "https://matrix.gateway.unifiedpush.org/_matrix/push/v1/notify"
private const val OWN_GATEWAY = "https://ntfy.example.org/_matrix/push/v1/notify"
private const val OTHER_OWN_GATEWAY = "https://push.example.com/_matrix/push/v1/notify"

class StonechatOwnGatewayGuardTest {
    private val removed = mutableListOf<String>()

    private fun guard(
        onlyOwn: Boolean,
        earlierGateway: String? = null,
        removal: Result<Unit> = Result.success(Unit),
    ) = StonechatOwnGatewayGuard(
        policy = { onlyOwn },
        unifiedPushStore = FakeUnifiedPushStore(getPushGatewayResult = { earlierGateway }),
        defaultPushGatewayHttpUrlProvider = FakeDefaultPushGatewayHttpUrlProvider { PUBLIC_GATEWAY },
        earlierPusherRemover = { clientSecret ->
            removed += clientSecret
            removal
        },
    )

    @Test
    fun `the endpoint's own gateway is not refused`() = runTest {
        assertThat(guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.Success(OWN_GATEWAY), SECRET)).isNull()
        assertThat(guard(onlyOwn = false).refusal(UnifiedPushGatewayResolverResult.Success(OWN_GATEWAY), SECRET)).isNull()
    }

    @Test
    fun `an endpoint on the public gateway itself is refused when the switch is on, and removes the earlier pusher`() = runTest {
        // Neon M14-3.1: a distributor can hand out an endpoint on the public gateway, and discovery then succeeds.
        assertThat(guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.Success(PUBLIC_GATEWAY), SECRET))
            .isInstanceOf(NoOwnGatewayException::class.java)
        assertThat(removed).containsExactly(SECRET)
    }

    @Test
    fun `an endpoint on the public gateway is accepted when the switch is off`() = runTest {
        assertThat(guard(onlyOwn = false).refusal(UnifiedPushGatewayResolverResult.Success(PUBLIC_GATEWAY), SECRET)).isNull()
        assertThat(removed).isEmpty()
    }

    @Test
    fun `the public gateway is recognised with a trailing dot, upper case letters and its default port`() = runTest {
        // Neon M14-3.2.
        val variants = listOf(
            "https://matrix.gateway.unifiedpush.org./_matrix/push/v1/notify",
            "https://MATRIX.Gateway.UnifiedPush.org/_matrix/push/v1/notify",
            "https://matrix.gateway.unifiedpush.org:443/_matrix/push/v1/notify",
        )
        for (variant in variants) {
            assertThat(guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.Success(variant), SECRET))
                .isInstanceOf(NoOwnGatewayException::class.java)
        }
    }

    @Test
    fun `an unreachable push server keeps an earlier own gateway only on the same port`() = runTest {
        val earlier = "https://ntfy.example.org:8443/_matrix/push/v1/notify"
        assertThat(guard(onlyOwn = true, earlierGateway = earlier).refusal(UnifiedPushGatewayResolverResult.Error(earlier), SECRET)).isNull()
        assertThat(
            guard(onlyOwn = true, earlierGateway = earlier)
                .refusal(UnifiedPushGatewayResolverResult.Error("https://ntfy.example.org:9443/_matrix/push/v1/notify"), SECRET)
        ).isInstanceOf(OwnGatewayUnreachableException::class.java)
        assertThat(
            guard(onlyOwn = true, earlierGateway = earlier)
                .refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET)
        ).isInstanceOf(OwnGatewayUnreachableException::class.java)
    }

    @Test
    fun `a stored public gateway is removed when the switch is turned on, without a new endpoint`() = runTest {
        // Neon M14-3.3.
        assertThat(guard(onlyOwn = true, earlierGateway = PUBLIC_GATEWAY).refuseStoredPublicGateway(SECRET))
            .isInstanceOf(NoOwnGatewayException::class.java)
        assertThat(removed).containsExactly(SECRET)
    }

    @Test
    fun `a stored public gateway that cannot be removed says so`() = runTest {
        val refusal = guard(onlyOwn = true, earlierGateway = PUBLIC_GATEWAY, removal = Result.failure(IllegalStateException("offline")))
            .refuseStoredPublicGateway(SECRET)
        assertThat(refusal).isInstanceOf(EarlierPusherNotRemovedException::class.java)
    }

    @Test
    fun `a stored own gateway, or none, is left alone when the switch is turned on`() = runTest {
        assertThat(guard(onlyOwn = true, earlierGateway = OWN_GATEWAY).refuseStoredPublicGateway(SECRET)).isNull()
        assertThat(guard(onlyOwn = true, earlierGateway = null).refuseStoredPublicGateway(SECRET)).isNull()
        assertThat(removed).isEmpty()
    }

    @Test
    fun `no Matrix gateway with the switch off falls back as Element does`() = runTest {
        assertThat(guard(onlyOwn = false).refusal(UnifiedPushGatewayResolverResult.NoMatrixGateway, SECRET)).isNull()
    }

    @Test
    fun `no Matrix gateway with the switch on is refused`() = runTest {
        assertThat(guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.NoMatrixGateway, SECRET))
            .isInstanceOf(NoOwnGatewayException::class.java)
    }

    @Test
    fun `an invalid endpoint URL with the switch on is refused, and with it off falls back`() = runTest {
        assertThat(guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.ErrorInvalidUrl, SECRET))
            .isInstanceOf(NoOwnGatewayException::class.java)
        assertThat(guard(onlyOwn = false).refusal(UnifiedPushGatewayResolverResult.ErrorInvalidUrl, SECRET)).isNull()
    }

    @Test
    fun `an unreachable push server with an earlier own gateway keeps it`() = runTest {
        assertThat(guard(onlyOwn = true, earlierGateway = OWN_GATEWAY).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET)).isNull()
    }

    @Test
    fun `an unreachable push server with no earlier gateway, or only the public one, is refused when the switch is on`() = runTest {
        assertThat(guard(onlyOwn = true, earlierGateway = null).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET))
            .isInstanceOf(OwnGatewayUnreachableException::class.java)
        assertThat(guard(onlyOwn = true, earlierGateway = PUBLIC_GATEWAY).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET))
            .isInstanceOf(OwnGatewayUnreachableException::class.java)
        assertThat(guard(onlyOwn = false, earlierGateway = null).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET)).isNull()
    }

    @Test
    fun `an unreachable push server keeps an earlier own gateway only on the same host`() = runTest {
        assertThat(guard(onlyOwn = true, earlierGateway = OTHER_OWN_GATEWAY).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET))
            .isInstanceOf(OwnGatewayUnreachableException::class.java)
        assertThat(guard(onlyOwn = false, earlierGateway = OTHER_OWN_GATEWAY).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET))
            .isNull()
    }

    @Test
    fun `a refusal removes the earlier pusher`() = runTest {
        assertThat(guard(onlyOwn = true, earlierGateway = PUBLIC_GATEWAY).refusal(UnifiedPushGatewayResolverResult.NoMatrixGateway, SECRET))
            .isInstanceOf(NoOwnGatewayException::class.java)
        assertThat(removed).containsExactly(SECRET)
    }

    @Test
    fun `a refusal whose earlier pusher cannot be removed says so`() = runTest {
        val refusal = guard(onlyOwn = true, removal = Result.failure(IllegalStateException("offline")))
            .refusal(UnifiedPushGatewayResolverResult.NoMatrixGateway, SECRET)
        assertThat(refusal).isInstanceOf(EarlierPusherNotRemovedException::class.java)
        assertThat(refusal?.message).doesNotContain("http")
    }

    @Test
    fun `nothing is removed when nothing is refused`() = runTest {
        guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.Success(OWN_GATEWAY), SECRET)
        guard(onlyOwn = false).refusal(UnifiedPushGatewayResolverResult.NoMatrixGateway, SECRET)
        guard(onlyOwn = true, earlierGateway = OWN_GATEWAY).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET)
        assertThat(removed).isEmpty()
    }

    @Test
    fun `the host is all that is kept of an endpoint`() {
        assertThat(StonechatEndpointHost.of("https://ntfy.example.org/upAbCdEf123?up=1")).isEqualTo("ntfy.example.org")
        assertThat(StonechatEndpointHost.of("https://ntfy.example.org:8443/upAbCdEf123")).isEqualTo("ntfy.example.org")
        assertThat(StonechatEndpointHost.of("https://Ntfy.Example.org./upAbCdEf123")).isEqualTo("ntfy.example.org")
        // The resolver parses with java.net.URL, so a name java.net.URI cannot parse is still a host (Neon audit M14-6).
        assertThat(StonechatEndpointHost.of("https://ntfy_server.example.org/upAbCdEf123")).isEqualTo("ntfy_server.example.org")
        assertThat(StonechatEndpointHost.of("not a url")).isEqualTo(StonechatEndpointHost.UNKNOWN)
        assertThat(StonechatEndpointHost.of("")).isEqualTo(StonechatEndpointHost.UNKNOWN)
    }

    @Test
    fun `the refusals carry no URL`() {
        assertThat(NoOwnGatewayException().message).doesNotContain("http")
        assertThat(OwnGatewayUnreachableException().message).doesNotContain("http")
    }
}
