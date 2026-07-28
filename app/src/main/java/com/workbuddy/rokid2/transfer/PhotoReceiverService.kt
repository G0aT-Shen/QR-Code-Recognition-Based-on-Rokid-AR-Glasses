package com.workbuddy.rokid2.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.workbuddy.rokid2.R
import com.workbuddy.rokid2.MainActivity
import java.util.concurrent.atomic.AtomicInteger

class PhotoReceiverService : Service(),
    PhotoReceiverServer.Listener {

    private lateinit var receiver: PhotoReceiverServer
    private lateinit var discovery: PhoneDiscoveryServer
    private val receivedCount = AtomicInteger(0)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, notification("等待眼镜照片"))
        receiver = PhotoReceiverServer(applicationContext, this)
        discovery = PhoneDiscoveryServer { peer ->
            if (peer == "发现服务启动失败") {
                publishStatus(peer)
            } else {
                updateNotification("眼镜已发现手机")
            }
        }
        receiver.start()
        discovery.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        discovery.stop()
        receiver.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onReceiverStatus(message: String) {
        publishStatus(message)
        updateNotification(message)
    }

    override fun onPhotoReceived(record: PhotoRecord, duplicate: Boolean) {
        val count = if (duplicate) receivedCount.get() else receivedCount.incrementAndGet()
        val message = if (duplicate) {
            "重复上传已确认：${record.fileName}"
        } else {
            "照片已保存到相册 ROKID2：${record.fileName}"
        }
        publishStatus(message)
        sendBroadcast(
            Intent(ACTION_PHOTO)
                .setPackage(packageName)
                .putExtra(EXTRA_PHOTO_ID, record.photoId)
                .putExtra(EXTRA_STORAGE_URI, record.storageUri)
                .putExtra(EXTRA_LEGACY_PATH, record.legacyFilePath)
                .putExtra(EXTRA_SHA256, record.sha256)
                .putExtra(EXTRA_DUPLICATE, duplicate),
        )
        updateNotification("已接收 $count 张，最近：${record.fileName}")
    }

    private fun publishStatus(message: String) {
        sendBroadcast(
            Intent(ACTION_STATUS)
                .setPackage(packageName)
                .putExtra(EXTRA_MESSAGE, message),
        )
    }

    private fun createNotificationChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "眼镜照片接收",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "保持眼镜照片接收和自动发现服务运行"
            },
        )
    }

    private fun notification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ROKID2 照片接收")
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification(text))
    }

    companion object {
        const val ACTION_STATUS = "com.workbuddy.rokid2.receiver.STATUS"
        const val ACTION_PHOTO = "com.workbuddy.rokid2.receiver.PHOTO"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_PHOTO_ID = "photo_id"
        const val EXTRA_STORAGE_URI = "storage_uri"
        const val EXTRA_LEGACY_PATH = "legacy_path"
        const val EXTRA_SHA256 = "sha256"
        const val EXTRA_DUPLICATE = "duplicate"
        private const val CHANNEL_ID = "glasses_photo_receiver"
        private const val NOTIFICATION_ID = 8765
    }
}