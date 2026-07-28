package com.workbuddy.rokid2

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.workbuddy.rokid2.transfer.PhoneDiscoveryServer
import com.workbuddy.rokid2.transfer.PhotoHistoryRepository
import com.workbuddy.rokid2.transfer.PhotoIntegrity
import com.workbuddy.rokid2.transfer.PhotoReceiverServer
import com.workbuddy.rokid2.transfer.PhotoReceiverService
import com.workbuddy.rokid2.transfer.PhotoRecord
import com.workbuddy.rokid2.ui.theme.Rokid2Theme
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var historyRepository: PhotoHistoryRepository
    private val historyExecutor = Executors.newSingleThreadExecutor()

    private var receiverStatus by mutableStateOf("正在启动后台照片接收服务")
    private var receiverDetail by mutableStateOf("")
    private var latestPhoto by mutableStateOf<Bitmap?>(null)
    private var latestPhotoPath by mutableStateOf<String?>(null)
    private var photoHistory by mutableStateOf<List<PhotoRecord>>(emptyList())
    private var selectedPhoto by mutableStateOf<PhotoRecord?>(null)
    private var pendingDelete by mutableStateOf<PhotoRecord?>(null)

    private val receiverEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                PhotoReceiverService.ACTION_STATUS -> {
                    receiverStatus = intent.getStringExtra(PhotoReceiverService.EXTRA_MESSAGE)
                        ?: receiverStatus
                }
                PhotoReceiverService.ACTION_PHOTO -> {
                    val photoId = intent.getStringExtra(PhotoReceiverService.EXTRA_PHOTO_ID) ?: return
                    val sha = intent.getStringExtra(PhotoReceiverService.EXTRA_SHA256).orEmpty()
                    val duplicate = intent.getBooleanExtra(
                        PhotoReceiverService.EXTRA_DUPLICATE,
                        false,
                    )
                    receiverDetail = "photoId：$photoId\nSHA-256：$sha"
                    receiverStatus = if (duplicate) {
                        "重复上传已确认，未生成重复照片"
                    } else {
                        "照片已保存到系统相册 Pictures/ROKID2"
                    }
                    loadReceivedPhoto(photoId)
                    reloadHistory()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        historyRepository = PhotoHistoryRepository(applicationContext)
        ContextCompat.registerReceiver(
            this,
            receiverEvents,
            IntentFilter().apply {
                addAction(PhotoReceiverService.ACTION_STATUS)
                addAction(PhotoReceiverService.ACTION_PHOTO)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ContextCompat.startForegroundService(
            this,
            Intent(this, PhotoReceiverService::class.java),
        )
        requestNotificationPermission()
        reloadHistory()
        enableEdgeToEdge()
        setContent {
            Rokid2Theme {
                var selectedTab by rememberSaveable { mutableIntStateOf(0) }
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        PrimaryTabRow(selectedTabIndex = selectedTab) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                text = { Text("接收") },
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                text = { Text("照片（${photoHistory.size}）") },
                            )
                        }
                        if (selectedTab == 0) {
                            ReceiverTab()
                        } else {
                            PhotoHistoryTab(
                                records = photoHistory,
                                repository = historyRepository,
                                onOpen = { selectedPhoto = it },
                            )
                        }
                    }
                }

                selectedPhoto?.let { record ->
                    PhotoDetailDialog(
                        record = record,
                        repository = historyRepository,
                        onDismiss = { selectedPhoto = null },
                        onShare = { sharePhoto(record) },
                        onDelete = { pendingDelete = record },
                    )
                }
                pendingDelete?.let { record ->
                    AlertDialog(
                        onDismissRequest = { pendingDelete = null },
                        title = { Text("删除照片") },
                        text = { Text("将从系统相册和本 App 历史中删除 ${record.fileName}。") },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    pendingDelete = null
                                    selectedPhoto = null
                                    deletePhoto(record)
                                },
                            ) { Text("删除") }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingDelete = null }) { Text("取消") }
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::historyRepository.isInitialized) reloadHistory()
    }

    @Composable
    private fun ReceiverTab() {
        val healthy = !receiverStatus.contains("失败") &&
            !receiverStatus.contains("停止") &&
            !receiverStatus.contains("错误")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "眼镜照片接收",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "物理键拍摄后自动回传到本机",
                        modifier = Modifier.padding(top = 3.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(
                                if (healthy) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error,
                                CircleShape,
                            ),
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        if (healthy) "接收中" else "需检查",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = if (healthy) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.errorContainer,
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        if (healthy) "接收服务运行中" else "接收服务需要检查",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        receiverStatus,
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column {
                Text(
                    "连接信息",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "眼镜与手机需要处于同一局域网",
                    modifier = Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        ReceiverInfoRow(
                            "接收地址",
                            "http://" + PhotoReceiverServer.localAddress() + ":" +
                                PhotoReceiverServer.PORT + PhotoReceiverServer.PATH,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ReceiverInfoRow(
                            "自动发现",
                            "UDP " + PhoneDiscoveryServer.DISCOVERY_PORT,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ReceiverInfoRow("保存位置", "Pictures/ROKID2")
                    }
                }
            }

            Column {
                Text(
                    "最近接收",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                latestPhoto?.let { bitmap ->
                    Card(
                        modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "最近接收的眼镜照片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f),
                        )
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                latestPhotoPath?.substringAfterLast('/') ?: "最近照片",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            if (receiverDetail.isNotEmpty()) {
                                Text(
                                    receiverDetail,
                                    modifier = Modifier.padding(top = 6.dp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                "已保存到系统相册 · 在“照片”中查看详情",
                                modifier = Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                } ?: Surface(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            "暂无照片",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "按下眼镜物理键后，照片会显示在这里",
                            modifier = Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3001)
        }
    }

    private fun reloadHistory() {
        historyExecutor.execute {
            val records = historyRepository.list()
            val newest = records.firstOrNull()
            val newestBitmap = newest?.let { historyRepository.decode(it, 1600) }
            runOnUiThread {
                photoHistory = records
                selectedPhoto = selectedPhoto?.let { selected ->
                    records.firstOrNull { it.photoId == selected.photoId }
                }
                latestPhoto = newestBitmap
                latestPhotoPath = newest?.let { photoPathLabel(it) }
                receiverDetail = newest?.let { photoSummary(it) }.orEmpty()
            }
        }
    }
    private fun loadReceivedPhoto(photoId: String) {
        historyExecutor.execute {
            val record = historyRepository.find(photoId) ?: return@execute
            val bitmap = historyRepository.decode(record, 1600)
            runOnUiThread {
                latestPhoto = bitmap
                latestPhotoPath = if (record.storageUri.isNotEmpty()) {
                    "相册：Pictures/ROKID2/${record.fileName}"
                } else {
                    record.legacyFilePath
                }
            }
        }
    }

    private fun sharePhoto(record: PhotoRecord) {
        val uri = historyRepository.shareUri(record) ?: runCatching {
            FileProvider.getUriForFile(
                this,
                "com.workbuddy.rokid2.files",
                File(record.legacyFilePath),
            )
        }.getOrNull() ?: return
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "分享照片",
            ),
        )
    }

    private fun deletePhoto(record: PhotoRecord) {
        historyExecutor.execute {
            val deleted = historyRepository.delete(record)
            val records = historyRepository.list()
            val newest = records.firstOrNull()
            val newestBitmap = newest?.let { historyRepository.decode(it, 1600) }
            runOnUiThread {
                photoHistory = records
                receiverStatus = if (deleted) "照片已删除" else "照片删除失败"
                latestPhoto = newestBitmap
                latestPhotoPath = newest?.let { photoPathLabel(it) }
                receiverDetail = newest?.let { photoSummary(it) }.orEmpty()
            }
        }
    }

    private fun photoPathLabel(record: PhotoRecord): String =
        if (record.storageUri.isNotEmpty()) record.fileName else record.legacyFilePath

    private fun photoSummary(record: PhotoRecord): String =
        record.width.toString() + " × " + record.height + "  ·  " +
            formatBytes(record.byteCount) + "  ·  " +
            if (record.integrity == PhotoIntegrity.VERIFIED) "SHA-256 已校验"
            else "历史导入"
    override fun onDestroy() {
        runCatching { unregisterReceiver(receiverEvents) }
        historyExecutor.shutdownNow()
        super.onDestroy()
    }
}

@Composable
private fun ReceiverInfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            modifier = Modifier.width(76.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}
@Composable
private fun PhotoHistoryTab(
    records: List<PhotoRecord>,
    repository: PhotoHistoryRepository,
    onOpen: (PhotoRecord) -> Unit,
) {
    var dateFilter by rememberSaveable { mutableIntStateOf(0) }
    var integrityFilter by rememberSaveable { mutableIntStateOf(0) }
    val now = System.currentTimeMillis()
    val startOfToday = remember(now / DAY_MILLIS) {
        java.time.LocalDate.now()
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }
    val filtered = records.filter { record ->
        val dateMatches = when (dateFilter) {
            1 -> record.receivedAtMillis >= startOfToday
            2 -> record.receivedAtMillis >= now - 7 * DAY_MILLIS
            else -> true
        }
        val integrityMatches = when (integrityFilter) {
            1 -> record.integrity == PhotoIntegrity.VERIFIED
            2 -> record.integrity == PhotoIntegrity.LEGACY
            else -> true
        }
        dateMatches && integrityMatches
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .padding(top = 10.dp, bottom = 6.dp),
        ) {
            PhotoFilterRow(
                label = "时间",
                options = listOf("全部", "今天", "7 天"),
                selected = dateFilter,
                onSelected = { dateFilter = it },
            )
            PhotoFilterRow(
                label = "状态",
                options = listOf("全部", "已校验", "历史导入"),
                selected = integrityFilter,
                onSelected = { integrityFilter = it },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    filtered.size.toString() + " 张照片",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    "Pictures/ROKID2",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "没有符合条件的照片",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "调整上方筛选条件后再试",
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 12.dp,
                    top = 6.dp,
                    end = 12.dp,
                    bottom = 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.photoId }) { record ->
                    PhotoHistoryItem(record, repository) { onOpen(record) }
                }
            }
        }
    }
}

@Composable
private fun PhotoFilterRow(
    label: String,
    options: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.width(36.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        options.forEachIndexed { index, option ->
            FilterChip(
                selected = selected == index,
                onClick = { onSelected(index) },
                label = { Text(option) },
            )
        }
    }
}
@Composable
private fun PhotoHistoryItem(
    record: PhotoRecord,
    repository: PhotoHistoryRepository,
    onOpen: () -> Unit,
) {
    val bitmap by rememberPhotoBitmap(repository, record, 320)
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = record.fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(88.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    record.fileName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    formatTimestamp(record.receivedAtMillis),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    record.width.toString() + " × " + record.height +
                        "  ·  " + formatBytes(record.byteCount),
                    modifier = Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (record.integrity == PhotoIntegrity.VERIFIED) {
                        "SHA-256 已校验"
                    } else {
                        "历史导入"
                    },
                    modifier = Modifier.padding(top = 7.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (record.integrity == PhotoIntegrity.VERIFIED) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                )
            }
            Text(
                "查看",
                modifier = Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
@Composable
private fun PhotoDetailDialog(
    record: PhotoRecord,
    repository: PhotoHistoryRepository,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val bitmap by rememberPhotoBitmap(repository, record, 1600)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(record.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(max = 560.dp),
            ) {
                bitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = record.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .clip(RoundedCornerShape(6.dp)),
                    )
                }
                Text(
                    "接收时间：${formatTimestamp(record.receivedAtMillis)}\n" +
                        "拍摄时间：${record.capturedAt.ifEmpty { "未知" }}\n" +
                        "尺寸：${record.width} × ${record.height}\n" +
                        "大小：${formatBytes(record.byteCount)}\n" +
                        "设备：${record.deviceId.ifEmpty { "未知" }}\n" +
                        "photoId：${record.photoId}\n" +
                        "SHA-256：${record.sha256.ifEmpty { "历史照片未记录" }}",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onShare) { Text("分享") }
                TextButton(onClick = onDelete) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
        shape = RoundedCornerShape(8.dp),
    )
}

@Composable
private fun rememberPhotoBitmap(
    repository: PhotoHistoryRepository,
    record: PhotoRecord,
    maxDimension: Int,
) = produceState<Bitmap?>(initialValue = null, record.photoId, maxDimension) {
    value = withContext(Dispatchers.IO) {
        repository.decode(record, maxDimension)
    }
}

private fun formatTimestamp(value: Long): String = DateTimeFormatter
    .ofPattern("yyyy-MM-dd HH:mm:ss")
    .withZone(ZoneId.systemDefault())
    .format(Instant.ofEpochMilli(value))

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private const val DAY_MILLIS = 24L * 60 * 60 * 1000