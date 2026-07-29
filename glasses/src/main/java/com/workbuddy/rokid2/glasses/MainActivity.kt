package com.workbuddy.rokid2.glasses

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import android.view.View
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {
    private val uploadExecutor = Executors.newSingleThreadExecutor()
    private val discoveryExecutor = Executors.newSingleThreadScheduledExecutor()
    private val capturing = AtomicBoolean(false)
    private var imageCapture: ImageCapture? = null
    private lateinit var uploadStore: PendingUploadStore
    private lateinit var deviceId: String
    private lateinit var statusView: TextView
    private lateinit var endpointView: TextView
    private lateinit var resultView: TextView
    private lateinit var queueView: TextView

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) bindCamera() else showStatus("未获得相机权限，无法拍照", true)
        }

    private val shutterReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_SHUTTER_CLICK) return
            if (isOrderedBroadcast) runCatching { abortBroadcast() }
            showStatus("已接管镜腿物理键，正在拍照")
            capturePhoto()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY

        applyLaunchConfiguration(intent)
        val photoDirectory = File(
            getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir,
            "original",
        )
        uploadStore = PendingUploadStore(photoDirectory)
        deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
            ?: "rokid-glasses"

        buildUi()
        registerShutterReceiver()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            bindCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
        schedulePendingUploads(forceDiscovery = true)
        startPeriodicDiscovery()
    }

    private fun applyLaunchConfiguration(intent: Intent) {
        val address = intent.getStringExtra(EXTRA_RECEIVER_URL)
        val token = intent.getStringExtra(EXTRA_RECEIVER_TOKEN)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().apply {
            address?.trim()?.takeIf { it.isNotEmpty() }?.let { putString(KEY_ADDRESS, it) }
            token?.trim()?.takeIf { it.isNotEmpty() }?.let { putString(KEY_TOKEN, it) }
        }.apply()
    }

    private fun buildUi() {
        val pad = dp(18)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, dp(12), pad, dp(12))
            setBackgroundColor(Color.BLACK)
        }
        root.addView(label("ROKID2 原图拍照", 24f, Color.WHITE))
        root.addView(label("镜腿单击拍照 · 自动寻找手机", 14f, 0xff9ca3af.toInt()))

        endpointView = label(currentEndpoint(), 12f, 0xffd1d5db.toInt())
        root.addView(endpointView, matchWidth(dp(48)))

        resultView = label("", 14f, 0xff4ade80.toInt()).apply {
            visibility = View.GONE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(0x3300ff00.toInt())
        }
        root.addView(resultView, matchWidth(ViewGroup.LayoutParams.WRAP_CONTENT))

        queueView = label("待传：${uploadStore.pending().size} 张", 14f, 0xfffacc15.toInt())
        root.addView(queueView, matchWidth(dp(36)))

        val discover = Button(this).apply {
            text = "自动查找手机"
            setOnClickListener { schedulePendingUploads(forceDiscovery = true) }
            setButtonStyle()
        }
        root.addView(discover, matchWidth(dp(46)))

        val testCapture = Button(this).apply {
            text = "立即拍照（调试）"
            setOnClickListener { capturePhoto() }
            setButtonStyle()
        }
        root.addView(testCapture, matchWidth(dp(46)))

        val retry = Button(this).apply {
            text = "重试全部待传照片"
            setOnClickListener { schedulePendingUploads(forceDiscovery = true) }
            setButtonStyle()
        }
        root.addView(retry, matchWidth(dp(46)))

        statusView = label("正在初始化 CameraX", 15f, 0xff4ade80.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(statusView, matchWidth(ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)
    }

    private fun registerShutterReceiver() {
        val filter = IntentFilter(ACTION_SHUTTER_CLICK).apply {
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY
        }
        ContextCompat.registerReceiver(
            applicationContext,
            shutterReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    private fun bindCamera() {
        showStatus("正在绑定眼镜相机")
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener(
            {
                try {
                    val provider = future.get()
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .setJpegQuality(100)
                        .build()
                    provider.unbindAll()
                    provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, capture)
                    imageCapture = capture
                    showStatus("物理键已接管，相机就绪")
                } catch (e: Exception) {
                    showStatus("相机初始化失败：${e.message}", true)
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun capturePhoto() {
        val capture = imageCapture
        if (capture == null) {
            showStatus("相机尚未就绪", true)
            return
        }
        if (!capturing.compareAndSet(false, true)) {
            showStatus("正在处理上一张照片")
            return
        }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val output = File(uploadStore.pending().firstOrNull()?.file?.parentFile
            ?: File(getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir, "original"),
            "ROKID_$timestamp.jpg",
        )
        output.parentFile?.mkdirs()
        showStatus("正在拍摄原始 JPEG")
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(output).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                    capturing.set(false)
                    showStatus("照片已落盘，正在生成校验值")
                    uploadExecutor.execute {
                        val pending = uploadStore.enqueue(output)
                        runOnUiThread {
                            updateQueue()
                            showStatus("已加入待传队列：${pending.file.length()} 字节")
                        }
                        processPendingUploads(forceDiscovery = true)
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    capturing.set(false)
                    showStatus(
                        "拍照失败(${exception.imageCaptureError})：${exception.message}",
                        true,
                    )
                }
            },
        )
    }

    private fun schedulePendingUploads(forceDiscovery: Boolean) {
        uploadExecutor.execute { processPendingUploads(forceDiscovery) }
    }

    private fun processPendingUploads(forceDiscovery: Boolean) {
        var endpoint = currentEndpoint()
        var discovered = false
        if (forceDiscovery) {
            runOnUiThread { showStatus("正在自动寻找手机") }
            discoverPhone()?.let {
                endpoint = it.endpoint
                saveEndpoint(endpoint, it.token)
                discovered = true
            }
        }

        val pending = uploadStore.pending()
        runOnUiThread { updateQueue() }
        if (pending.isEmpty()) {
            runOnUiThread {
                showStatus(
                    if (discovered) "手机连接已确认，没有待传照片"
                    else "未发现手机；仍可拍照，照片会保留待传",
                    error = !discovered,
                )
            }
            return
        }

        pending.forEachIndexed { index, photo ->
            var lastError: String? = null
            var uploaded = false
            for (attempt in 1..3) {
                runOnUiThread {
                    showStatus("回传 ${index + 1}/${pending.size}，第 $attempt/3 次")
                }
                try {
                    postJpeg(endpoint, currentToken(), photo)
                    uploadStore.markComplete(photo)
                    uploaded = true
                    runOnUiThread {
                        updateQueue()
                        showStatus("回传成功：${photo.file.name}，SHA-256 已确认")
                    }
                    break
                } catch (e: Exception) {
                    lastError = e.message ?: e.javaClass.simpleName
                    discoverPhone()?.let {
                        endpoint = it.endpoint
                        saveEndpoint(endpoint, it.token)
                    }
                    if (attempt < 3) Thread.sleep(700L * attempt)
                }
            }
            if (!uploaded) {
                runOnUiThread {
                    updateQueue()
                    showStatus("回传失败：$lastError；已保留待传任务", true)
                }
                return
            }
        }
    }

    private fun discoverPhone(): DiscoveredPhone? = runCatching {
        PhoneDiscoveryClient().discover(currentToken())
    }.getOrNull()

    /** 后台定时（每30秒）尝试发现手机，确保 IP 实时同步 */
    private fun startPeriodicDiscovery() {
        discoveryExecutor.scheduleWithFixedDelay(
            {
                val current = currentEndpoint()
                discoverPhone()?.let { phone ->
                    if (phone.endpoint != current) {
                        saveEndpoint(phone.endpoint, phone.token)
                        runOnUiThread {
                            showStatus("已自动发现手机：${phone.endpoint}")
                        }
                        // 发现新手机，立即重试待传照片
                        schedulePendingUploads(forceDiscovery = false)
                    }
                }
            },
            PERIODIC_SECONDS, PERIODIC_SECONDS, TimeUnit.SECONDS,
        )
    }

    private fun saveEndpoint(endpoint: String, token: String) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_ADDRESS, endpoint)
            .putString(KEY_TOKEN, token)
            .apply()
        runOnUiThread { endpointView.text = endpoint }
    }

    private fun postJpeg(endpoint: String, token: String, photo: PendingPhoto) {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 5_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "image/jpeg")
            connection.setRequestProperty("X-Upload-Token", token)
            connection.setRequestProperty("X-Filename", photo.file.name)
            connection.setRequestProperty("X-Photo-Id", photo.photoId)
            connection.setRequestProperty("X-Image-Sha256", photo.sha256)
            connection.setRequestProperty("X-Captured-At", photo.capturedAt)
            connection.setRequestProperty("X-Device-Id", deviceId)
            connection.setFixedLengthStreamingMode(photo.file.length())
            photo.file.inputStream().buffered().use { input ->
                connection.outputStream.buffered().use { output -> input.copyTo(output) }
            }
            val responseCode = connection.responseCode
            val responseBody = (if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            })?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (responseCode !in 200..299) {
                throw IllegalStateException("手机返回 HTTP $responseCode $responseBody")
            }
            if (!responseBody.contains("\"saved\":true") ||
                !responseBody.contains("\"sha256\":\"${photo.sha256}\"")
            ) {
                throw IllegalStateException("手机未确认照片哈希")
            }
            // 解析查询结果并展示
            val result = parseResult(responseBody)
            if (result != null) {
                runOnUiThread { updateResultCard(result) }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseResult(responseBody: String): String? = runCatching {
        val json = org.json.JSONObject(responseBody)
        if (!json.has("result")) return null
        json.getJSONObject("result").toString()
    }.getOrNull()

    private fun updateResultCard(resultJson: String) {
        val text = runCatching {
            val json = org.json.JSONObject(resultJson)
            val matched = json.optBoolean("matched", true)
            val scannedValue = json.optString("scannedValue", "")
            val dev = json.optJSONObject("device")
            val maint = json.optJSONObject("maintenance")
            val rec = json.optJSONObject("recognition")

            // Build barcode/OCR summary line
            val recLine = buildRecognitionSummary(rec)

            if (!matched || dev == null || dev.optString("name", "") == "未识别到设备") {
                buildString {
                    if (!recLine.isNullOrBlank()) appendLine(recLine)
                    // Scanned barcode but not in DB — show the exact scanned value
                    if (scannedValue.isNotEmpty()) {
                        append("设备库中无此编号：$scannedValue")
                    } else {
                        append("未在设备库中找到匹配设备")
                        if (recLine.isNullOrBlank()) append("，未检测到条码或文字")
                    }
                }
            } else {
                buildString {
                    appendLine(dev.getString("name"))
                    appendLine("位置：${dev.getString("room")} / ${dev.getString("rack")}")
                    val contractStatus = when (maint?.getString("contractStatus")) {
                        "active" -> "有效"
                        "expired" -> "已过期"
                        "expiring" -> "即将到期"
                        else -> maint?.getString("contractStatus") ?: "未知"
                    }
                    val warrantyEnd = maint?.getString("warrantyEndDate") ?: ""
                    if (warrantyEnd.isNotEmpty()) {
                        appendLine("维保：${contractStatus}，${warrantyEnd} 到期")
                    } else {
                        appendLine("维保：${contractStatus}")
                    }
                    val nextMaint = maint?.getString("nextMaintenanceAt") ?: ""
                    if (nextMaint.isNotEmpty()) appendLine("下次维保：$nextMaint")
                    val incidents = maint?.optInt("openIncidentCount", 0) ?: 0
                    if (incidents > 0) appendLine("未关闭故障：$incidents")
                    if (!recLine.isNullOrBlank()) appendLine(recLine)
                }
            }
        }.getOrElse { "查询结果解析失败" }
        resultView.text = text
        resultView.visibility = View.VISIBLE
    }

    private fun buildRecognitionSummary(rec: org.json.JSONObject?): String? {
        if (rec == null) return null
        val barcode = rec.optJSONObject("barcode")
        val ocr = rec.optJSONObject("ocr")
        val parts = mutableListOf<String>()
        if (barcode != null && barcode.optBoolean("found", false)) {
            val value = barcode.optString("value", "")
            if (value.isNotEmpty()) parts.add("条码：$value")
        }
        if (ocr != null && ocr.optBoolean("found", false)) {
            val lines = ocr.optJSONArray("lines")
            if (lines != null && lines.length() > 0) {
                val first = lines.optString(0, "")
                if (first.isNotEmpty()) parts.add("OCR：$first")
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" | ")
    }

    private fun currentEndpoint(): String = getSharedPreferences(PREFS, MODE_PRIVATE)
        .getString(KEY_ADDRESS, DEFAULT_ADDRESS)
        ?: DEFAULT_ADDRESS

    private fun currentToken(): String = getSharedPreferences(PREFS, MODE_PRIVATE)
        .getString(KEY_TOKEN, DEFAULT_TOKEN)
        ?: DEFAULT_TOKEN

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ENTER) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ENTER && event?.repeatCount == 0) {
            capturePhoto()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onDestroy() {
        runCatching { applicationContext.unregisterReceiver(shutterReceiver) }
        imageCapture = null
        uploadExecutor.shutdownNow()
        discoveryExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun updateQueue() {
        queueView.text = "待传：${uploadStore.pending().size} 张"
    }

    private fun showStatus(message: String, error: Boolean = false) {
        statusView.text = message
        statusView.setTextColor(if (error) 0xfff87171.toInt() else 0xff4ade80.toInt())
    }

    private fun label(text: String, size: Float, color: Int) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun matchWidth(height: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        height,
    ).apply { topMargin = dp(4) }

    /** 按钮样式：默认透明方框（白边），选中/按下时填充半透明白色 */
    private fun Button.setButtonStyle() {
        val radius = dp(8).toFloat()
        val borderWidth = dp(1)

        // 默认：透明填充 + 白色边框 + 白色文字
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setStroke(borderWidth, 0x66ffffff.toInt())
            setColor(Color.TRANSPARENT)
        }

        // 按下/选中：半透明白色填充
        val pressed = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(0x33ffffff.toInt())
        }

        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed, android.R.attr.state_enabled), pressed)
            addState(intArrayOf(android.R.attr.state_focused, android.R.attr.state_enabled), pressed)
            addState(intArrayOf(android.R.attr.state_selected, android.R.attr.state_enabled), pressed)
            addState(intArrayOf(), normal)
        }

        background = states
        setTextColor(Color.WHITE)
        textSize = 14f
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val ACTION_SHUTTER_CLICK =
            "com.android.action.ACTION_SPRITE_BUTTON_CLICK"
        private const val PREFS = "receiver"
        private const val KEY_ADDRESS = "address"
        private const val KEY_TOKEN = "token"
        private const val DEFAULT_ADDRESS =
            "http://192.168.3.20:8765/api/v1/glasses/photos"
        private const val DEFAULT_TOKEN = "rokid-scan"
        private const val EXTRA_RECEIVER_URL = "receiver_url"
        private const val EXTRA_RECEIVER_TOKEN = "receiver_token"
        private const val PERIODIC_SECONDS = 30L
    }
}