package com.workbuddy.rokid2.glasses

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class DiscoveredPhone(
    val endpoint: String,
    val token: String,
)

class PhoneDiscoveryClient {
    /**
     * 发现手机：先 UDP 广播（快），失败则 TCP 子网扫描（可靠）。
     * @param token 上传令牌
     * @return 发现的手机端点，null 表示未找到
     */
    fun discover(token: String): DiscoveredPhone? {
        // 第一优先级：UDP 广播（局域网内通常 < 2 秒）
        discoverByUdp(token)?.let { return it }

        // 第二优先级：TCP 子网扫描（UDP 被防火墙/路由器拦截时也能工作）
        return discoverByTcpScan(token)
    }

    // ─── UDP 广播 ────────────────────────────────────────────

    private fun discoverByUdp(token: String): DiscoveredPhone? {
        return runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = UDP_TIMEOUT_MS
                val request = "$DISCOVERY_MAGIC|$token".toByteArray(Charsets.UTF_8)
                broadcastAddresses().forEach { address ->
                    runCatching {
                        socket.send(DatagramPacket(request, request.size, address, DISCOVERY_PORT))
                    }
                }
                val deadline = System.currentTimeMillis() + UDP_TIMEOUT_MS
                val buffer = ByteArray(1024)
                while (System.currentTimeMillis() < deadline) {
                    val response = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(response)
                    } catch (_: SocketTimeoutException) {
                        return@runCatching null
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
                null
            }
        }.getOrNull()
    }

    private fun broadcastAddresses(): Set<InetAddress> {
        val addresses = linkedSetOf(InetAddress.getByName("255.255.255.255"))
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.interfaceAddresses }
            .mapNotNullTo(addresses) { it.broadcast }
        return addresses
    }

    // ─── TCP 子网扫描 ────────────────────────────────────────

    /**
     * 在眼镜所在子网内扫描 TCP 8765 端口，找到手机接收服务。
     * 并行扫描，超时短，总耗时通常 < 3 秒。
     */
    private fun discoverByTcpScan(token: String): DiscoveredPhone? {
        val targets = subnetTargets() ?: return null
        if (targets.isEmpty()) return null

        val result = AtomicReference<DiscoveredPhone>()
        val latch = CountDownLatch(targets.size)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(
            minOf(targets.size, MAX_PARALLEL)
        )

        try {
            targets.forEach { ip ->
                pool.execute {
                    try {
                        val endpoint = tryConnect(ip)
                        if (endpoint != null && result.get() == null) {
                            result.set(DiscoveredPhone(endpoint, token))
                            // 已找到，不再等剩余任务
                            while (latch.count > 0) latch.countDown()
                        }
                    } finally {
                        latch.countDown()
                    }
                }
            }
            latch.await(TCP_SCAN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } finally {
            pool.shutdownNow()
        }

        return result.get()
    }

    /**
     * 尝试 TCP 连接指定 IP 的 8765 端口，成功则返回 endpoint URL。
     */
    private fun tryConnect(ip: String): String? {
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, TCP_PORT), TCP_CONNECT_TIMEOUT_MS)
                // 连接成功即确认手机在此 IP 上运行
                "http://$ip:$TCP_PORT$PHOTO_PATH"
            }
        }.getOrNull()
    }

    /**
     * 从眼镜当前 IP 推导子网，返回需要扫描的 IP 列表。
     * 例如眼镜 IP=192.168.3.20 → 扫描 192.168.3.2~254（排除自己）。
     */
    private fun subnetTargets(): List<String>? {
        val myIp = mySiteLocalIp() ?: return null
        val prefix = myIp.substringBeforeLast('.')
        if (prefix.isEmpty() || prefix == myIp) return null

        val targets = mutableListOf<String>()
        for (host in SUBNET_SCAN_RANGE) {
            val ip = "$prefix.$host"
            if (ip != myIp) targets.add(ip)
        }
        return targets
    }

    /**
     * 获取眼镜自己的 site-local IPv4 地址，优先 WiFi (wlan) 接口。
     */
    private fun mySiteLocalIp(): String? {
        val all = NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }

        // 优先 wifi
        val wifiAddr = all.find { it.name.startsWith("wlan", ignoreCase = true) }
            ?.inetAddresses?.toList()
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }

        val fallback = all.flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }

        return wifiAddr?.hostAddress ?: fallback?.hostAddress
    }

    companion object {
        private const val DISCOVERY_PORT = 8766
        private const val DISCOVERY_MAGIC = "ROKID2_DISCOVER_V1"
        private const val RESPONSE_MAGIC = "ROKID2_PHONE_V1"
        private const val UDP_TIMEOUT_MS = 2500

        // TCP 扫描参数
        private const val TCP_PORT = 8765
        private const val TCP_CONNECT_TIMEOUT_MS = 80    // 单 IP 连接超时
        private const val TCP_SCAN_TIMEOUT_MS = 4000L    // 总扫描超时
        private const val MAX_PARALLEL = 40               // 最大并行连接数
        private const val PHOTO_PATH = "/api/v1/glasses/photos"
        private val SUBNET_SCAN_RANGE = 2..254             // 扫描 .2 到 .254
    }
}
