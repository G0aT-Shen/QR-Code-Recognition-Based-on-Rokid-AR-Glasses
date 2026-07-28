package com.workbuddy.rokid2.glasses

import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.Properties
import java.util.UUID

data class PendingPhoto(
    val file: File,
    val marker: File,
    val photoId: String,
    val capturedAt: String,
    val sha256: String,
)

class PendingUploadStore(
    private val directory: File,
) {
    init {
        directory.mkdirs()
    }

    fun enqueue(file: File): PendingPhoto {
        val pending = PendingPhoto(
            file = file,
            marker = markerFor(file),
            photoId = UUID.randomUUID().toString(),
            capturedAt = Instant.now().toString(),
            sha256 = sha256(file),
        )
        Properties().apply {
            setProperty("file", file.absolutePath)
            setProperty("photoId", pending.photoId)
            setProperty("capturedAt", pending.capturedAt)
            setProperty("sha256", pending.sha256)
        }.also { properties ->
            pending.marker.outputStream().buffered().use { output ->
                properties.store(output, null)
            }
        }
        return pending
    }

    fun pending(): List<PendingPhoto> = directory
        .listFiles { file -> file.name.endsWith(MARKER_SUFFIX) }
        .orEmpty()
        .mapNotNull(::load)
        .sortedBy { it.capturedAt }

    fun markComplete(photo: PendingPhoto) {
        photo.marker.delete()
    }

    private fun load(marker: File): PendingPhoto? = runCatching {
        val properties = Properties().apply {
            marker.inputStream().buffered().use(::load)
        }
        val file = File(properties.getProperty("file"))
        if (!file.exists()) {
            marker.delete()
            return@runCatching null
        }
        PendingPhoto(
            file = file,
            marker = marker,
            photoId = properties.getProperty("photoId"),
            capturedAt = properties.getProperty("capturedAt"),
            sha256 = properties.getProperty("sha256"),
        )
    }.getOrNull()

    private fun markerFor(file: File): File = File(file.parentFile, file.name + MARKER_SUFFIX)

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MARKER_SUFFIX = ".pending"
    }
}