package com.workbuddy.rokid2.domain

/**
 * 维保/巡检 Demo 的领域模型（纯 Kotlin，不依赖 Android，便于 JVM 单测）。
 * 后续阶段 3 落地真实 CMDB/EAM 时，仅需替换 MockAssetService 的实现。
 */

enum class DeviceCategory(val jsonName: String) {
    SERVER("server"),
    SWITCH("switch"),
    UPS("ups");

    companion object {
        fun fromJson(value: String?): DeviceCategory? =
            entries.firstOrNull { it.jsonName.equals(value, ignoreCase = true) }
    }
}

data class Device(
    val assetId: String,
    val name: String,
    val category: DeviceCategory,
    val brand: String,
    val model: String,
    val serialNumber: String,
    val room: String,
    val rack: String,
    val owner: String,
    val status: String, // running / stopped / fault
)

data class Maintenance(
    val provider: String,
    val contractStatus: String, // active / expired / expiring
    val warrantyEndDate: String,
    val lastMaintenanceAt: String,
    val nextMaintenanceAt: String,
    val openIncidentCount: Int,
    val riskLevel: String, // low / medium / high
)

enum class CheckSeverity { CRITICAL, WARNING }

data class InspectionItem(
    val id: String,
    val label: String,
    val expected: String,
    val actual: String,
    val pass: Boolean,
    val severity: CheckSeverity, // 仅在未通过时有意义
)

data class InspectionTemplate(
    val category: DeviceCategory,
    val title: String,
    val items: List<InspectionItem>,
)

/**
 * 判定等级：PASS 全部通过；ATTENTION 存在警告项或维保即将/已经过期；FAIL 存在严重项不通过。
 */
data class InspectionVerdict(
    val level: String, // PASS / ATTENTION / FAIL / UNKNOWN
    val failedCount: Int,
    val summary: String,
)

data class QueryResult(
    val device: Device,
    val maintenance: Maintenance,
    val template: InspectionTemplate,
    val verdict: InspectionVerdict,
)
