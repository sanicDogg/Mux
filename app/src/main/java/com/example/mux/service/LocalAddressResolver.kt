package com.example.mux.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Resolves the IPv4 address a desktop client can reach this device on, so the dashboard can show
 * a real `http://192.168.1.42:8080` instead of a `<device-ip>` placeholder.
 *
 * The address is read from the **currently bound** network rather than from an interface scan:
 * with Wi-Fi and a VPN (or Tuna's own tunnel interface) both up, the first `wlan0` address is
 * frequently not the one an inbound LAN connection would arrive on.
 */
object LocalAddressResolver {

    private const val LAN_INTERFACE_PREFIX = "wlan"

    /** `null` when no reachable IPv4 address exists (mobile data only, airplane mode, ...). */
    fun resolve(context: Context): String? =
        (resolveFromActiveNetwork(context) ?: resolveFromInterfaces())?.takeIf { it.isNotBlank() }

    /** `true` when a LAN address is available for the "Local Wi-Fi" tab. */
    fun isAvailable(context: Context): Boolean = resolve(context) != null

    /** Resolved address of [network], or `null` when it is not a LAN-capable IPv4 network. */
    internal fun fromNetwork(manager: ConnectivityManager, network: Network): String? {
        if (!isLanCapable(manager.getNetworkCapabilities(network))) return null
        return manager.getLinkProperties(network)?.linkAddresses?.firstIpv4()
    }

    private fun resolveFromActiveNetwork(context: Context): String? = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = manager.activeNetwork ?: return null
        fromNetwork(manager, network)
    }.getOrNull()

    private fun isLanCapable(capabilities: NetworkCapabilities?): Boolean {
        if (capabilities == null) return false
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        ) {
            return false
        }
        // A Wi-Fi network without IPv4 still reports TRANSPORT_WIFI; requiring
        // NET_CAPABILITY_INTERNET avoids advertising an address clients cannot dial.
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Fallback for OEMs where [ConnectivityManager] reports nothing useful. */
    private fun resolveFromInterfaces(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()
            ?.asSequence()
            ?.filter { it.isUp && !it.isLoopback }
            ?.sortedByDescending { it.name.startsWith(LAN_INTERFACE_PREFIX) }
            ?.flatMap { it.inetAddresses.asSequence() }
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
            ?.substringBefore('%')
    }.getOrNull()

    private fun List<LinkAddress>.firstIpv4(): String? =
        firstOrNull { it.address is Inet4Address }
            ?.address
            ?.hostAddress
            ?.substringBefore('%')
}
