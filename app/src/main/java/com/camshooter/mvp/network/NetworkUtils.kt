package com.camshooter.mvp.network

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {
    fun getLocalIpv4Address(): String {
        val candidates = mutableListOf<Pair<Int, String>>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                val priority = when {
                    name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") -> 1
                    name.startsWith("eth") || name.startsWith("rndis") -> 2
                    else -> 3
                }
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { ip -> candidates.add(priority to ip) }
                    }
                }
            }
        } catch (_: Exception) {
            return "127.0.0.1"
        }
        return candidates.minByOrNull { it.first }?.second ?: "127.0.0.1"
    }
}
