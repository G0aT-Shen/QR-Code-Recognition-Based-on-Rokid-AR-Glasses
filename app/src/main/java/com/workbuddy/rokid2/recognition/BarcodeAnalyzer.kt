package com.workbuddy.rokid2.recognition

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class BarcodeAnalyzer(private val context: Context) {

    fun analyze(file: File): BarcodeResult? {
        if (!file.exists() || file.length() < 4) return null
        val uri = Uri.fromFile(file)
        val inputImage = try {
            InputImage.fromFilePath(context, uri)
        } catch (e: Exception) {
            return null
        }
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        val scanner = BarcodeScanning.getClient(options)
        return try {
            val latch = CountDownLatch(1)
            var barcodes: List<Barcode>? = null
            scanner.process(inputImage)
                .addOnSuccessListener { result -> barcodes = result; latch.countDown() }
                .addOnFailureListener { latch.countDown() }
            latch.await(10, TimeUnit.SECONDS)
            if (barcodes.isNullOrEmpty()) {
                BarcodeResult(found = false, value = "", barcodeFormat = "")
            } else {
                val best = barcodes!![0]
                BarcodeResult(
                    found = true,
                    value = best.rawValue ?: "",
                    barcodeFormat = formatName(best.format),
                )
            }
        } catch (e: Exception) {
            null
        } finally {
            scanner.close()
        }
    }

    private fun formatName(format: Int): String = when (format) {
        Barcode.FORMAT_QR_CODE -> "QR_CODE"
        Barcode.FORMAT_CODE_128 -> "CODE_128"
        Barcode.FORMAT_CODE_39 -> "CODE_39"
        Barcode.FORMAT_CODE_93 -> "CODE_93"
        Barcode.FORMAT_CODABAR -> "CODABAR"
        Barcode.FORMAT_DATA_MATRIX -> "DATA_MATRIX"
        Barcode.FORMAT_EAN_8 -> "EAN_8"
        Barcode.FORMAT_EAN_13 -> "EAN_13"
        Barcode.FORMAT_ITF -> "ITF"
        Barcode.FORMAT_UPC_A -> "UPC_A"
        Barcode.FORMAT_UPC_E -> "UPC_E"
        Barcode.FORMAT_PDF417 -> "PDF417"
        Barcode.FORMAT_AZTEC -> "AZTEC"
        else -> "UNKNOWN"
    }
}
