package com.workbuddy.rokid2.transfer

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.InputStream
import java.util.Properties

enum class PhotoIntegrity {
    VERIFIED,
    LEGACY,
}

data class PhotoRecord(
    val photoId: String,
    val storageUri: String,
    val legacyFilePath: String,
    val fileName: String,
    val sha256: String,
    val capturedAt: String,
    val receivedAtMillis: Long,
    val deviceId: String,
    val byteCount: Long,
    val width: Int,
    val height: Int,
    val integrity: PhotoIntegrity,
)

class PhotoHistoryRepository(
    private val context: Context,
) {
    private val resolver = context.contentResolver
    private val metadataDirectory = File(context.filesDir, "photo_history").apply { mkdirs() }
    private val legacyDirectory = File(
        context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
        "glasses",
    ).apply { mkdirs() }

    @Synchronized
    fun saveToGallery(source: File, requestedName: String, metadata: ReceivedPhoto): PhotoRecord {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, requestedName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/ROKID2",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("无法创建相册照片")
        try {
            resolver.openOutputStream(uri, "w")?.buffered().use { output ->
                requireNotNull(output) { "无法写入相册照片" }
                source.inputStream().buffered().use { input -> input.copyTo(output) }
            }
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )
            val dimensions = dimensions(uri)
            val record = PhotoRecord(
                photoId = metadata.photoId,
                storageUri = uri.toString(),
                legacyFilePath = "",
                fileName = queryDisplayName(uri) ?: requestedName,
                sha256 = metadata.sha256,
                capturedAt = metadata.capturedAt,
                receivedAtMillis = System.currentTimeMillis(),
                deviceId = metadata.deviceId,
                byteCount = querySize(uri) ?: source.length(),
                width = dimensions.first,
                height = dimensions.second,
                integrity = PhotoIntegrity.VERIFIED,
            )
            writeMetadata(record)
            source.delete()
            return record
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    @Synchronized
    fun list(): List<PhotoRecord> {
        val records = metadataDirectory
            .listFiles { file -> file.isFile && file.extension == "meta" }
            .orEmpty()
            .mapNotNull(::readMetadata)
            .filter(::exists)
            .toMutableList()
        val knownLegacyPaths = records.mapTo(mutableSetOf()) { it.legacyFilePath }
        legacyDirectory
            .listFiles { file -> file.isFile && file.extension.equals("jpg", true) }
            .orEmpty()
            .filterNot { it.absolutePath in knownLegacyPaths }
            .mapTo(records, ::legacyRecord)
        return records.sortedByDescending { it.receivedAtMillis }
    }

    @Synchronized
    fun find(photoId: String): PhotoRecord? {
        val record = readMetadata(metadataFile(photoId)) ?: return null
        return record.takeIf(::exists)
    }

    @Synchronized
    fun removeMissing(photoId: String) {
        metadataFile(photoId).delete()
    }

    @Synchronized
    fun delete(record: PhotoRecord): Boolean {
        val deleted = if (record.storageUri.isNotEmpty()) {
            resolver.delete(Uri.parse(record.storageUri), null, null) > 0 || !exists(record)
        } else {
            val file = File(record.legacyFilePath)
            !file.exists() || file.delete()
        }
        if (deleted) metadataFile(record.photoId).delete()
        return deleted
    }

    fun exists(record: PhotoRecord): Boolean = if (record.storageUri.isNotEmpty()) {
        runCatching {
            resolver.openFileDescriptor(Uri.parse(record.storageUri), "r")?.use { true } ?: false
        }.getOrDefault(false)
    } else {
        File(record.legacyFilePath).exists()
    }

    fun open(record: PhotoRecord): InputStream? = if (record.storageUri.isNotEmpty()) {
        resolver.openInputStream(Uri.parse(record.storageUri))
    } else {
        File(record.legacyFilePath).takeIf { it.exists() }?.inputStream()
    }

    fun decode(record: PhotoRecord, maxDimension: Int): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(record)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > maxDimension ||
            bounds.outHeight / sample > maxDimension
        ) {
            sample *= 2
        }
        return open(record)?.use {
            BitmapFactory.decodeStream(
                it,
                null,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }
    }
    fun shareUri(record: PhotoRecord): Uri? =
        record.storageUri.takeIf { it.isNotEmpty() }?.let(Uri::parse)

    private fun writeMetadata(record: PhotoRecord) {
        Properties().apply {
            setProperty("photoId", record.photoId)
            setProperty("storageUri", record.storageUri)
            setProperty("legacyFilePath", record.legacyFilePath)
            setProperty("fileName", record.fileName)
            setProperty("sha256", record.sha256)
            setProperty("capturedAt", record.capturedAt)
            setProperty("receivedAtMillis", record.receivedAtMillis.toString())
            setProperty("deviceId", record.deviceId)
            setProperty("byteCount", record.byteCount.toString())
            setProperty("width", record.width.toString())
            setProperty("height", record.height.toString())
            setProperty("integrity", record.integrity.name)
        }.also { properties ->
            metadataFile(record.photoId).outputStream().buffered().use { output ->
                properties.store(output, null)
            }
        }
    }

    private fun readMetadata(file: File): PhotoRecord? = runCatching {
        val properties = Properties().apply {
            file.inputStream().buffered().use { load(it) }
        }
        PhotoRecord(
            photoId = properties.getProperty("photoId"),
            storageUri = properties.getProperty("storageUri").orEmpty(),
            legacyFilePath = properties.getProperty("legacyFilePath").orEmpty(),
            fileName = properties.getProperty("fileName"),
            sha256 = properties.getProperty("sha256").orEmpty(),
            capturedAt = properties.getProperty("capturedAt").orEmpty(),
            receivedAtMillis = properties.getProperty("receivedAtMillis").toLong(),
            deviceId = properties.getProperty("deviceId").orEmpty(),
            byteCount = properties.getProperty("byteCount").toLong(),
            width = properties.getProperty("width").toInt(),
            height = properties.getProperty("height").toInt(),
            integrity = PhotoIntegrity.valueOf(properties.getProperty("integrity")),
        )
    }.getOrNull()

    private fun legacyRecord(file: File): PhotoRecord {
        val dimensions = dimensions(file)
        return PhotoRecord(
            photoId = "legacy-${file.nameWithoutExtension}-${file.lastModified()}",
            storageUri = "",
            legacyFilePath = file.absolutePath,
            fileName = file.name,
            sha256 = "",
            capturedAt = "",
            receivedAtMillis = file.lastModified(),
            deviceId = "",
            byteCount = file.length(),
            width = dimensions.first,
            height = dimensions.second,
            integrity = PhotoIntegrity.LEGACY,
        )
    }

    private fun dimensions(uri: Uri): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        return options.outWidth.coerceAtLeast(0) to options.outHeight.coerceAtLeast(0)
    }

    private fun dimensions(file: File): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return options.outWidth.coerceAtLeast(0) to options.outHeight.coerceAtLeast(0)
    }

    private fun queryDisplayName(uri: Uri): String? = resolver.query(
        uri,
        arrayOf(MediaStore.Images.Media.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        cursor.takeIf { it.moveToFirst() }?.getString(0)
    }

    private fun querySize(uri: Uri): Long? = resolver.query(
        uri,
        arrayOf(MediaStore.Images.Media.SIZE),
        null,
        null,
        null,
    )?.use { cursor ->
        cursor.takeIf { it.moveToFirst() }?.getLong(0)
    }

    private fun metadataFile(photoId: String): File = File(
        metadataDirectory,
        photoId.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".meta",
    )
}