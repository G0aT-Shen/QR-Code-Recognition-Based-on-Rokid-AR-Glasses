package com.workbuddy.rokid2.glasses

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

data class DiscoveredPhone(
    val endpoint: String,
    val token: String,
)

class PhoneDiscoveryClient {
    fun discover(token: String): DiscoveredPhone? {
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = TIMEOUT_MS
            val request = "$DISCOVERY_MAGIC|$token".toByteArray(Charsets.UTF_8)
            broadcastAddresses().forEach { address ->
                runCatching {
                    socket.send(
                        DatagramPacket(request, request.size, address, DISCOVERY_PORT),
                    )
                }
            }
            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            val buffer = ByteArray(1024)
            while (System.currentTimeMillis() < deadline) {
                val response = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(response)
                } catch (_: SocketTimeoutException) {
                    return null
                }
                val value = String(response.data, 0, response.length, Charsets.UTF_8)
                val parts = value.split('|')
                if (parts.size == 3 &&
                    parts[0] == RESPONSE_MAGIC &&
                    parts[2] == token &&
                    parts[1].startsWith("http://")
                ) {
                    return DiscoveredPhone(parts[1], parts[2])
                }
            }
        }
        return null
    }

    private fun broadcastAddresses(): Set<InetAddress> {
        val addresses = linkedSetOf(InetAddress.getByName("255.255.255.255"))
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.interfaceAddresses }
            .mapNotNullTo(addresses) { it.broadcast }
        return addresses
    }

    companion object {
        private const val DISCOVERY_PORT = 8766
        private const val DISCOVERY_MAGIC = "ROKID2_DISCOVER_V1"
        private const val RESPONSE_MAGIC = "ROKID2_PHONE_V1"
        private const val TIMEOUT_MS = 1800
    }
}