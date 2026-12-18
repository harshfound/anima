package com.anima.app.core.network

import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale

class SsrfBlockedException(message: String) : IOException(message)

/**
 * Validates outbound HTTP(S) URLs and resolved IP addresses against SSRF targets:
 * loopback, unspecified, private RFC1918, CGNAT, link-local / cloud metadata (169.254.169.254),
 * multicast, and IPv6 unique-local ranges.
 */
class SsrfGuard(
    internal val allowLoopbackForTesting: Boolean = false,
    private val dnsResolver: (String) -> List<InetAddress> = { host ->
        InetAddress.getAllByName(host).toList()
    },
) {
    fun validateUrlSyntaxOnly(rawUrl: String): HttpUrl {
        val parsed = rawUrl.trim().toHttpUrlOrNull()
            ?: throw SsrfBlockedException("Invalid or unsupported URL: $rawUrl")

        if (parsed.scheme != "http" && parsed.scheme != "https") {
            throw SsrfBlockedException("Blocked non-HTTP(S) scheme: ${parsed.scheme}")
        }

        val host = parsed.host.lowercase(Locale.ROOT)
        if (!allowLoopbackForTesting && isBlockedHostname(host)) {
            throw SsrfBlockedException("Blocked local/internal hostname: $host")
        }
        val bareHost = host.removeSurrounding("[", "]")
        if (isNumericIpLiteral(bareHost)) {
            val literalAddress = runCatching { InetAddress.getByName(bareHost) }.getOrNull()
                ?: throw SsrfBlockedException("Invalid IP literal: $host")
            if (isBlockedAddress(literalAddress)) {
                throw SsrfBlockedException("Blocked SSRF target IP ${literalAddress.hostAddress} for host $host")
            }
        }
        return parsed
    }

    private fun isNumericIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        return parts.size == 4 && parts.all { part ->
            val n = part.toIntOrNull()
            n != null && n in 0..255
        }
    }

    fun validateUrl(rawUrl: String): HttpUrl {
        val parsed = validateUrlSyntaxOnly(rawUrl)
        val host = parsed.host.lowercase(Locale.ROOT)

        val resolved = try {
            dnsResolver(host)
        } catch (_: UnknownHostException) {
            throw SsrfBlockedException("DNS resolution failed for host: $host")
        }

        if (resolved.isEmpty()) {
            throw SsrfBlockedException("No addresses resolved for host: $host")
        }

        for (address in resolved) {
            if (isBlockedAddress(address)) {
                throw SsrfBlockedException("Blocked SSRF target IP ${address.hostAddress} for host $host")
            }
        }
        return parsed
    }

    fun isBlockedAddress(address: InetAddress): Boolean {
        if (allowLoopbackForTesting && address.isLoopbackAddress) {
            return false
        }
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }

        return when (address) {
            is Inet4Address -> isBlockedIpv4(address.address)
            is Inet6Address -> isBlockedIpv6(address.address)
            else -> true
        }
    }

    private fun isBlockedHostname(host: String): Boolean =
        host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host == "metadata.google.internal" ||
            host == "metadata"

    private fun isBlockedIpv4(bytes: ByteArray): Boolean {
        if (bytes.size != 4) return true
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF

        return when {
            b0 == 0 -> true
            b0 == 10 -> true
            b0 == 100 && b1 in 64..127 -> true
            b0 == 127 -> true
            b0 == 169 && b1 == 254 -> true
            b0 == 172 && b1 in 16..31 -> true
            b0 == 192 && b1 == 168 -> true
            b0 == 192 && b1 == 0 && (bytes[2].toInt() and 0xFF) == 0 -> true
            b0 == 198 && (b1 == 18 || b1 == 19) -> true
            b0 >= 224 -> true
            else -> false
        }
    }

    private fun isBlockedIpv6(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return true
        val first = bytes[0].toInt() and 0xFF
        val second = bytes[1].toInt() and 0xFF

        if ((first and 0xFE) == 0xFC) return true
        if (first == 0xFE && (second and 0xC0) == 0x80) return true
        val isIpv4Mapped = (0..9).all { bytes[it] == 0.toByte() } &&
            bytes[10] == 0xFF.toByte() &&
            bytes[11] == 0xFF.toByte()
        if (isIpv4Mapped) {
            return isBlockedIpv4(bytes.copyOfRange(12, 16))
        }
        return false
    }

    fun wrapOkHttpClient(baseClient: OkHttpClient): OkHttpClient {
        val guard = this
        val guardedDns = Dns { hostname ->
            if (!allowLoopbackForTesting && isBlockedHostname(hostname.lowercase(Locale.ROOT))) {
                throw SsrfBlockedException("Blocked hostname: $hostname")
            }
            val addresses = dnsResolver(hostname)
            if (addresses.isEmpty()) {
                throw UnknownHostException("No addresses resolved for $hostname")
            }
            for (addr in addresses) {
                if (guard.isBlockedAddress(addr)) {
                    throw SsrfBlockedException("Blocked resolved IP ${addr.hostAddress} for $hostname")
                }
            }
            addresses
        }
        val redirectGuardInterceptor = Interceptor { chain ->
            val request = chain.request()
            validateUrl(request.url.toString())
            val response: Response = chain.proceed(request)
            if (response.isRedirect) {
                val location = response.header("Location")
                if (!location.isNullOrBlank()) {
                    val resolvedTarget = request.url.resolve(location)?.toString() ?: location
                    validateUrl(resolvedTarget)
                }
            }
            response
        }
        return baseClient.newBuilder()
            .dns(guardedDns)
            .addInterceptor(redirectGuardInterceptor)
            .build()
    }
}
