package com.netquota.app.network

import android.content.Context
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion

/**
 * Adds a home Wi-Fi network via Android 10+ WifiNetworkSuggestion API.
 * Benefits:
 * 1) Password is never shown to the member.
 * 2) Android automatically removes the suggested Wi-Fi if the app is uninstalled.
 */
object WifiProvisioner {

    fun suggestHomeWifi(context: Context, ssid: String, password: String): Boolean {
        val cleanSsid = ssid.trim()
        if (cleanSsid.isBlank()) return false
        return runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val builder = WifiNetworkSuggestion.Builder()
                .setSsid(cleanSsid)
                .setIsAppInteractionRequired(false)
            if (password.isNotEmpty()) {
                builder.setWpa2Passphrase(password)
            }
            val suggestion = builder.build()
            val status = wm.addNetworkSuggestions(listOf(suggestion))
            status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
        }.getOrDefault(false)
    }
}
