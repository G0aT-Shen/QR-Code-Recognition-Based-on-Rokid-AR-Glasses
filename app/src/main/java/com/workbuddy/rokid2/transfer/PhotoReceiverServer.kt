package com.workbuddy.rokid2.transfer

import android.content.Context
import com.workbuddy.rokid2.recognition.PhotoAnalyzer
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class ReceivedPhoto(
    val photoId: String,
    val sha256: String,
    val capturedAt: String,
    val deviceId: String,
)

class PhotoReceiverServer(
    private val context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onReceiverStatus(message: String)
        fun onPhotoReceived(record: PhotoRecord, duplicate: Boolean)
    }

    private val running = AtomicBoolean(false)
    private val acceptExecutor = Executors.newSingleThreadExecutor()
    private val clientExecutor = Executors.newCachedThreadPool()
    private val history = PhotoHistoryRepository(context)
    private val photoAnalyzer = PhotoAnalyzer(context)
    private val temporaryDirectory = File(
        context.getExternalFilesDir("Pictures"),
        "glasses",
    ).apply { mkdirs() }
    private var serverSocket: ServerSocket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        acceptExecutor.execute {
            try {
                val socket = ServerSocket(PORT).also { serverSocket = it }
                listener.onReceiverStatus("眼镜照片接收器运行中：${localAddress()}:$PORT")
                while (running.get()) {
                    val client = socket.accept()
                    clientExecutor.execute { handle(client) }
                }
            } catch (e: Exception) {
                if (running.get()) listener.onReceiverStatus("照片接收器启动失败：${e.message}")
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptExecutor.shutdownNow()
        clientExecutor.shutdownNow()
    }

    private fun handle(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 20_000
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            var temporary: File? = null
            try {
                val request = readLine(input) ?: return
                val parts = request.split(' ')
                val headers = linkedMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: throw IllegalArgumentException("请求头不完整")
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase()] =
                            line.substring(colon + 1).trim()
                    }
                }

                if (parts.size < 2 || parts[0] != "POST" || parts[1] != PATH) {
                    respond(output, 404, jsonError("not_found"))
                    return
                }
                if (headers["x-upload-token"] != TOKEN) {
                    respond(output, 401, jsonError("unauthorized"))
                    return
                }
                val length = headers["content-length"]?.toLongOrNull() ?: -1L
                if (length !in 4..MAX_BYTES) {
                    respond(output, 413, jsonError("invalid_image_size"))
                    return
                }

                val photoId = sanitizeId(headers["x-photo-id"]) ?: UUID.randomUUID().toString()
                val expectedSha = headers["x-image-sha256"]?.lowercase().orEmpty()
                val capturedAt = headers["x-captured-at"].orEmpty()
                val deviceId = headers["x-device-id"].orEmpty()
                val requested = headers["x-filename"].orEmpty()
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    .take(80)
                val name = requested.takeIf { it.endsWith(".jpg", true) }
                    ?: "rokid_${System.currentTimeMillis()}.jpg"
                temporary = File(temporaryDirectory, ".$photoId.part")
                val digest = MessageDigest.getInstance("SHA-256")
                temporary.outputStream().buffered().use { fileOut ->
                    var remaining = length
                    val buffer = ByteArray(16 * 1024)
                    while (remaining > 0) {
                        val count = input.read(
                            buffer,
                            0,
                            minOf(buffer.size.toLong(), remaining).toInt(),
                        )
                        if (count < 0) throw IllegalArgumentException("照片数据不完整")
                        fileOut.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        remaining -= count
                    }
                }
                val actualSha = digest.digest().toHex()
                if (expectedSha.isNotEmpty() && expectedSha != actualSha) {
                    temporary.delete()
                    respond(output, 422, jsonError("sha256_mismatch"))
                    return
                }
                if (!hasJpegMarkers(temporary)) {
                    temporary.delete()
                    respond(output, 415, jsonError("jpeg_required"))
                    return
                }

                val existing = history.find(photoId)
                if (existing != null) {
                    temporary.delete()
                    if (existing.sha256 == actualSha) {
                        respond(output, 200, jsonSuccess(photoId, actualSha, duplicate = true))
                        listener.onPhotoReceived(existing, duplicate = true)
                    } else {
                        respond(output, 409, jsonError("photo_id_conflict"))
                    }
                    return
                }

                history.removeMissing(photoId)
                val analysis = photoAnalyzer.analyze(temporary)
                val metadata = ReceivedPhoto(photoId, actualSha, capturedAt, deviceId)
                val record = history.saveToGallery(temporary, name, metadata)
                val resultJson = buildResultJson(analysis)
                respond(output, 201, jsonSuccess(photoId, actualSha, duplicate = false, result = resultJson))
                listener.onPhotoReceived(record, duplicate = false)
            } catch (e: Exception) {
                temporary?.delete()
                runCatching { respond(output, 400, jsonError("bad_request")) }
                listener.onReceiverStatus("接收照片失败：${e.message}")
            }
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val bytes = ArrayList<Byte>(128)
        while (bytes.size < 8192) {
            val value = input.read()
            if (value < 0) {
                return if (bytes.isEmpty()) null
                else bytes.toByteArray().toString(Charsets.US_ASCII)
            }
            if (value == '\n'.code) break
            if (value != '\r'.code) bytes.add(value.toByte())
        }
        return bytes.toByteArray().toString(Charsets.US_ASCII)
    }

    private fun hasJpegMarkers(file: File): Boolean {
        if (file.length() < 4) return false
        file.inputStream().buffered().use { input ->
            if (input.read() != 0xff || input.read() != 0xd8) return false
        }
        file.inputStream().use { input ->
            input.skip(file.length() - 2)
            return input.read() == 0xff && input.read() == 0xd9
        }
    }

    private fun sanitizeId(value: String?): String? = value
        ?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,80}")) }

    private fun respond(output: BufferedOutputStream, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            201 -> "Created"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            409 -> "Conflict"
            413 -> "Payload Too Large"
            415 -> "Unsupported Media Type"
            422 -> "Unprocessable Content"
            else -> "Error"
        }
        val headers = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun jsonSuccess(photoId: String, sha256: String, duplicate: Boolean, result: String = ""): String {
        val base = "{\"photoId\":\"$photoId\",\"saved\":true,\"sha256\":\"$sha256\",\"duplicate\":$duplicate"
        return if (result.isEmpty()) "$base}" else "$base,\"result\":$result}"
    }

    private fun buildResultJson(analysis: com.workbuddy.rokid2.recognition.AnalysisResult): String {
        val sb = StringBuilder()
        sb.append("{")

        // Device info (always include, with fallback if not matched)
        val dev = analysis.device
        sb.append("\"device\":{")
        sb.append("\"assetId\":\"${dev?.assetId ?: ""}\",")
        sb.append("\"name\":\"${dev?.name ?: "未识别到设备"}\",")
        sb.append("\"category\":\"${dev?.category ?: ""}\",")
        sb.append("\"brand\":\"${dev?.brand ?: ""}\",")
        sb.append("\"model\":\"${dev?.model ?: ""}\",")
        sb.append("\"serialNumber\":\"${dev?.serialNumber ?: ""}\",")
        sb.append("\"room\":\"${dev?.room ?: "位置未知"}\",")
        sb.append("\"rack\":\"${dev?.rack ?: ""}\",")
        sb.append("\"owner\":\"${dev?.owner ?: ""}\",")
        sb.append("\"status\":\"${dev?.status ?: ""}\"")
        sb.append("},")

        // Maintenance info
        val maint = analysis.maintenance
        sb.append("\"maintenance\":{")
        sb.append("\"provider\":\"${maint?.provider ?: "无维保信息"}\",")
        sb.append("\"contractStatus\":\"${maint?.contractStatus ?: "unknown"}\",")
        sb.append("\"warrantyEndDate\":\"${maint?.warrantyEndDate ?: ""}\",")
        sb.append("\"lastMaintenanceAt\":\"${maint?.lastMaintenanceAt ?: ""}\",")
        sb.append("\"nextMaintenanceAt\":\"${maint?.nextMaintenanceAt ?: ""}\",")
        sb.append("\"openIncidentCount\":${maint?.openIncidentCount ?: 0},")
        sb.append("\"riskLevel\":\"${maint?.riskLevel ?: "unknown"}\"")
        sb.append("},")

        // Recognition info
        sb.append("\"recognition\":{")
        if (analysis.barcode != null) {
            sb.append("\"barcode\":{")
            sb.append("\"found\":${analysis.barcode.found},")
            sb.append("\"value\":\"${analysis.barcode.value}\",")
            sb.append("\"format\":\"${analysis.barcode.barcodeFormat}\"")
            sb.append("},")
        }
        if (analysis.ocr != null) {
            sb.append("\"ocr\":{")
            sb.append("\"found\":${analysis.ocr.found},")
            val escapedText = analysis.ocr.fullText
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "")
            sb.append("\"fullText\":\"$escapedText\",")
            sb.append("\"lines\":[${analysis.ocr.lines.joinToString(",") { "\"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }}]")
            sb.append("},")
        }
        // Remove trailing comma
        if (sb.last() == ',') sb.setLength(sb.length - 1)
        sb.append("}")

        sb.append(",\"matched\":${analysis.matched}")
        if (analysis.scannedValue != null) {
            sb.append(",\"scannedValue\":\"${analysis.scannedValue}\"")
        }
        sb.append("}")
        return sb.toString()
    }

    private fun jsonError(error: String): String = "{\"saved\":false,\"error\":\"$error\"}"

    companion object {
        const val PORT = 8765
        const val PATH = "/api/v1/glasses/photos"
        const val TOKEN = "rokid-scan"
        private const val MAX_BYTES = 30L * 1024 * 1024

        // 缓存，避免每次调用因网卡顺序不同返回不同 IP
        private var cachedLocalAddress: String? = null

        fun localAddress(): String {
            cachedLocalAddress?.let { return it }
            val all = NetworkInterface.getNetworkInterfaces().toList()
                .filter { runCatching { it.isUp }.getOrDefault(false) }

            // 优先 WiFi (wlan)，其次其他 site-local IPv4，不依赖顺序
            val wifiAddress = all.find { it.name.startsWith("wlan", ignoreCase = true) }
                ?.inetAddresses?.toList()
                ?.filterIsInstance<Inet4Address>()
                ?.firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }

            val fallback = all.flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }

            cachedLocalAddress = wifiAddress?.hostAddress ?: fallback?.hostAddress ?: "未连接局域网"
            return cachedLocalAddress!!
        }
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }