/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.pushproviders.unifiedpush

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.pushproviders.unifiedpush.DefaultPushGatewayHttpUrlProvider
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushStore
import io.element.android.libraries.pushproviders.unifiedpush.UnregisterUnifiedPushUseCase
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import java.net.URL

/**
 * M14: the value of "Never use the public gateway" for the session that owns a UnifiedPush instance (its client secret).
 * Implemented by Stonechat's push module, so this provider module does not depend on a feature.
 */
fun interface StonechatOwnGatewayPolicy {
    suspend fun onlyOwnGateway(clientSecret: String): Boolean
}

/** M14: the push server has no Matrix gateway and the user refused the public one. Carries no URL. */
class NoOwnGatewayException : Exception("The push server has no Matrix gateway and the public gateway is refused")

/** M14: the push server could not be asked for its gateway, no own gateway is stored, and the user refused the public one. */
class OwnGatewayUnreachableException : Exception("The push server could not be reached and the public gateway is refused")

/**
 * M14 audit B1: the registration was refused, but the pusher registered earlier (possibly through the public gateway) could not
 * be removed from the homeserver, so pushes may still go through it. The next registration tries again. Carries no URL.
 */
class EarlierPusherNotRemovedException : Exception("The public gateway is refused but the earlier pusher could not be removed")

/**
 * M14 audit B1: removes the pusher this UnifiedPush instance registered earlier from the homeserver, and the stored endpoint and
 * gateway with it, without unregistering from the distributor. Used when a new registration is refused, so that a pusher that
 * goes through the public gateway does not stay in place.
 */
fun interface StonechatEarlierPusherRemover {
    suspend fun remove(clientSecret: String): Result<Unit>
}

@ContributesBinding(AppScope::class)
class DefaultStonechatEarlierPusherRemover(
    private val unifiedPushStore: UnifiedPushStore,
    private val pushClientSecret: PushClientSecret,
    private val matrixClientProvider: MatrixClientProvider,
    private val unregisterUnifiedPushUseCase: UnregisterUnifiedPushUseCase,
) : StonechatEarlierPusherRemover {
    override suspend fun remove(clientSecret: String): Result<Unit> {
        // Nothing complete is stored: no pusher can exist. Element's unregister would also unregister from the distributor
        // in this case, so it is not called.
        if (unifiedPushStore.getEndpoint(clientSecret) == null || unifiedPushStore.getPushGateway(clientSecret) == null) {
            unifiedPushStore.storeUpEndpoint(clientSecret, null)
            unifiedPushStore.storePushGateway(clientSecret, null)
            return Result.success(Unit)
        }
        val userId = pushClientSecret.getUserIdFromSecret(clientSecret)
            ?: return Result.failure(IllegalStateException("Unable to retrieve session"))
        return matrixClientProvider.getOrRestore(userId).flatMap { client ->
            unregisterUnifiedPushUseCase.unregister(client, clientSecret, unregisterUnifiedPush = false)
        }
    }
}

/**
 * M14: decides, after Element's gateway resolver has answered for a new endpoint, whether the registration must stop because
 * it would otherwise use the public gateway while "Never use the public gateway" is on.
 *
 * Element's [io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayUrlResolver] falls back to the default
 * gateway for [UnifiedPushGatewayResolverResult.NoMatrixGateway] and [UnifiedPushGatewayResolverResult.ErrorInvalidUrl], and
 * for [UnifiedPushGatewayResolverResult.Error] when no earlier gateway is stored. Those are the cases refused here. An
 * [UnifiedPushGatewayResolverResult.Error] keeps an earlier gateway, as Element does, only when it is not the public one and is
 * on the same server (host and port) as the new endpoint (audit S2, Neon M14-3). A [UnifiedPushGatewayResolverResult.Success]
 * is refused when the gateway it names is the public one: a distributor can hand out an endpoint on the public gateway itself.
 *
 * When it refuses, the pusher registered earlier is removed (audit B1): otherwise a pusher through the public gateway would stay
 * on the homeserver while the status says notifications have stopped.
 */
@Inject
class StonechatOwnGatewayGuard(
    private val policy: StonechatOwnGatewayPolicy,
    private val unifiedPushStore: UnifiedPushStore,
    private val defaultPushGatewayHttpUrlProvider: DefaultPushGatewayHttpUrlProvider,
    private val earlierPusherRemover: StonechatEarlierPusherRemover,
) {
    /**
     * Returns the failure to report instead of registering, or null to go on as Element does. On a refusal the earlier pusher
     * is removed first; if that fails, the failure says so.
     */
    suspend fun refusal(result: UnifiedPushGatewayResolverResult, clientSecret: String): Exception? {
        if (!policy.onlyOwnGateway(clientSecret)) return null
        val defaultGateway = defaultPushGatewayHttpUrlProvider.provide()
        val refusal = when (result) {
            is UnifiedPushGatewayResolverResult.Success ->
                if (StonechatEndpointHost.sameServer(result.gateway, defaultGateway)) NoOwnGatewayException() else null
            is UnifiedPushGatewayResolverResult.Error -> {
                val earlier = unifiedPushStore.getPushGateway(clientSecret)
                // The resolver's gateway is built from the new endpoint's host and port.
                val keepEarlier = earlier != null &&
                    StonechatEndpointHost.of(earlier) != StonechatEndpointHost.UNKNOWN &&
                    !StonechatEndpointHost.sameServer(earlier, defaultGateway) &&
                    StonechatEndpointHost.sameServer(earlier, result.gateway)
                if (keepEarlier) null else OwnGatewayUnreachableException()
            }
            UnifiedPushGatewayResolverResult.ErrorInvalidUrl,
            UnifiedPushGatewayResolverResult.NoMatrixGateway -> NoOwnGatewayException()
        } ?: return null
        return removeEarlierPusher(clientSecret, refusal)
    }

    /**
     * Neon M14-3: the user turned "Never use the public gateway" on while a pusher through the public gateway is registered.
     * No new endpoint is needed to settle that: when the stored gateway is the public one, the pusher is removed now. Returns
     * the failure to report ([NoOwnGatewayException], or [EarlierPusherNotRemovedException] when the removal failed), or null
     * when the stored gateway is not the public one and nothing was done.
     */
    suspend fun refuseStoredPublicGateway(clientSecret: String): Exception? {
        val stored = unifiedPushStore.getPushGateway(clientSecret) ?: return null
        if (!StonechatEndpointHost.sameServer(stored, defaultPushGatewayHttpUrlProvider.provide())) return null
        return removeEarlierPusher(clientSecret, NoOwnGatewayException())
    }

    /**
     * Neon M14-4: a new endpoint replaces a different one (ntfy was reinstalled or its data cleared, so it hands out a new topic).
     * The homeserver keys a pusher by its endpoint, so registering the new one would leave the old one behind, still sending to
     * the abandoned topic. The pusher of the old endpoint is removed first, and the stored endpoint and gateway with it.
     * Returns true when that was done; false when there was no different earlier endpoint, or when its removal failed (the
     * registration goes on in both cases).
     */
    suspend fun unsetReplacedEndpoint(clientSecret: String, newEndpoint: String): Boolean {
        val earlier = unifiedPushStore.getEndpoint(clientSecret) ?: return false
        if (earlier == newEndpoint) return false
        return earlierPusherRemover.remove(clientSecret).isSuccess
    }

    private suspend fun removeEarlierPusher(clientSecret: String, refusal: Exception): Exception =
        earlierPusherRemover.remove(clientSecret).fold(
            onSuccess = { refusal },
            onFailure = { EarlierPusherNotRemovedException() },
        )
}

/**
 * M14: the host name of an endpoint or gateway URL, the only part of it Stonechat logs or shows. The endpoint's path holds the
 * topic, which is a secret (whoever knows it can send pushes to the phone).
 *
 * The host is lower case and has no trailing dot: `example.org.` is the same server as `example.org` (Neon M14-3).
 */
object StonechatEndpointHost {
    const val UNKNOWN = "(no host)"

    fun of(url: String): String = parse(url)?.host ?: UNKNOWN

    /** True when both URLs are valid and name the same host and port (the scheme's default port when none is given). */
    fun sameServer(a: String, b: String): Boolean {
        val first = parse(a) ?: return false
        val second = parse(b) ?: return false
        return first.host == second.host && first.port == second.port
    }

    private class Server(val host: String, val port: Int)

    // Parsed as Element's gateway resolver parses the endpoint, with java.net.URL, so a host the resolver reaches is a host
    // shown here. java.net.URI gives no host for an underscore or a non-ASCII name (Neon audit M14-6).
    private fun parse(url: String): Server? {
        val parsed = try {
            URL(url)
        } catch (_: Exception) {
            return null
        }
        val host = parsed.host?.trimEnd('.')?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val port = if (parsed.port != -1) parsed.port else parsed.defaultPort
        return Server(host, port)
    }
}
