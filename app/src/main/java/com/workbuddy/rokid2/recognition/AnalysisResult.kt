package com.workbuddy.rokid2.recognition

data class BarcodeResult(
    val found: Boolean,
    val value: String,
    val barcodeFormat: String,
)

data class OcrResult(
    val found: Boolean,
    val fullText: String,
    val lines: List<String>,
)

data class DeviceInfo(
    val assetId: String,
    val name: String,
    val category: String,
    val brand: String,
    val model: String,
    val serialNumber: String,
    val room: String,
    val rack: String,
    val owner: String,
    val status: String,
)

data class MaintenanceInfo(
    val provider: String,
    val contractStatus: String,
    val warrantyEndDate: String,
    val lastMaintenanceAt: String,
    val nextMaintenanceAt: String,
    val openIncidentCount: Int,
    val riskLevel: String,
)

data class AnalysisResult(
    val barcode: BarcodeResult?,
    val ocr: OcrResult?,
    val device: DeviceInfo?,
    val maintenance: MaintenanceInfo?,
    val matched: Boolean,
    val scannedValue: String?,
)
