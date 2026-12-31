package com.netquota.app.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.security.MessageDigest

/**
 * Computes a SHA-256 fingerprint of the active Wi-Fi gateway/network without needing
 * GPS/location permission or storing router admin credentials.
 * Supports storing multiple fingerprints (e.g. 2.4G and 5G bands of the same router).
 */
object NetworkFingerprintHelper {

    fun getCurrentWifiFingerprint(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(network) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null

        val linkProps = cm.getLinkProperties(network) ?: return null
        val gateway = linkProps.routes
            .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress.orEmpty()
        val dns = linkProps.dnsServers
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .sorted()
            .joinToString(",")
        val iface = linkProps.interfaceName.orEmpty()

        val raw = "wifi|$gateway|$dns|$iface"
        return sha256Short(raw)
    }

    fun getCurrentGatewayIp(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return ""
        val linkProps = cm.getLinkProperties(network) ?: return ""
        return linkProps.routes
            .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress.orEmpty()
    }

    fun isHomeNetwork(
        context: Context,
        savedFingerprints: Set<String>,
        enforceOnlyAtHome: Boolean
    ): Boolean {
        if (!UsageTracker.isOnWifi(context)) return false
        if (!enforceOnlyAtHome || savedFingerprints.isEmpty()) return true
        val current = getCurrentWifiFingerprint(context) ?: return false
        return savedFingerprints.contains(current)
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
