package com.workbuddy.rokid2.transfer

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class PhoneDiscoveryServer(
    private val onDiscovery: (String) -> Unit,
) {
    private val running = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor()
    private var socket: DatagramSocket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        executor.execute {
            try {
                val server = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(DISCOVERY_PORT))
                }
                socket = server
                val buffer = ByteArray(1024)
                while (running.get()) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    server.receive(packet)
                    val request = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    if (request != "$DISCOVERY_MAGIC|${PhotoReceiverServer.TOKEN}") continue
                    val endpoint = "http://${PhotoReceiverServer.localAddress()}:" +
                        "${PhotoReceiverServer.PORT}${PhotoReceiverServer.PATH}"
                    val response = "$RESPONSE_MAGIC|$endpoint|${PhotoReceiverServer.TOKEN}"
                        .toByteArray(Charsets.UTF_8)
                    server.send(DatagramPacket(response, response.size, packet.address, packet.port))
                    onDiscovery(packet.address.hostAddress.orEmpty())
                }
            } catch (_: Exception) {
                if (running.get()) onDiscovery("发现服务启动失败")
            }
        }
    }

    fun stop() {
        running.set(false)
        socket?.close()
        socket = null
        executor.shutdownNow()
    }

    companion object {
        const val DISCOVERY_PORT = 8766
        const val DISCOVERY_MAGIC = "ROKID2_DISCOVER_V1"
        const val RESPONSE_MAGIC = "ROKID2_PHONE_V1"
    }
}