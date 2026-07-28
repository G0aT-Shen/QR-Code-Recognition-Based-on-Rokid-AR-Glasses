package com.workbuddy.rokid2.recognition

import android.content.Context
import java.io.File

class PhotoAnalyzer(context: Context) {

    private val equipmentRepo = EquipmentRepository()
    private val barcodeAnalyzer = BarcodeAnalyzer(context)
    private val ocrAnalyzer = OcrAnalyzer(context)

    fun analyze(file: File): AnalysisResult {
        // Step 1: Try barcode scanning first (the "identity card")
        val barcode = barcodeAnalyzer.analyze(file)

        // Step 2: If barcode found, it's the sole authority — exact match only, no OCR fallback
        if (barcode != null && barcode.found) {
            val entry = equipmentRepo.lookup(barcode.value)
            return AnalysisResult(
                barcode = barcode,
                ocr = null,
                device = entry?.device,
                maintenance = entry?.maintenance,
                matched = entry != null,
                scannedValue = barcode.value,
            )
        }

        // Step 3: No barcode found — try OCR as fallback (e.g. equipment name on label)
        val ocr = ocrAnalyzer.analyze(file)

        var entry: EquipmentEntry? = null
        var matched = false
        if (ocr != null && ocr.found) {
            entry = equipmentRepo.lookupByOcr(ocr.fullText)
            matched = entry != null
            if (!matched) {
                for (line in ocr.lines) {
                    entry = equipmentRepo.lookupByOcr(line)
                    if (entry != null) {
                        matched = true
                        break
                    }
                }
            }
        }

        return AnalysisResult(
            barcode = barcode,
            ocr = ocr,
            device = entry?.device,
            maintenance = entry?.maintenance,
            matched = matched,
            scannedValue = null,
        )
    }
}
