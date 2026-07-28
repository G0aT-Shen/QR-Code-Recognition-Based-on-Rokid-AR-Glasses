package com.workbuddy.rokid2.recognition

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OcrAnalyzer(private val context: Context) {

    private val recognizer = TextRecognition.getClient(
        ChineseTextRecognizerOptions.Builder().build(),
    )

    fun analyze(file: File): OcrResult? {
        if (!file.exists() || file.length() < 4) return null
        val uri = Uri.fromFile(file)
        val inputImage = try {
            InputImage.fromFilePath(context, uri)
        } catch (e: Exception) {
            return null
        }
        return try {
            val latch = CountDownLatch(1)
            var result: com.google.mlkit.vision.text.Text? = null
            recognizer.process(inputImage)
                .addOnSuccessListener { text -> result = text; latch.countDown() }
                .addOnFailureListener { latch.countDown() }
            latch.await(10, TimeUnit.SECONDS)
            val text = result ?: return null
            val lines = mutableListOf<String>()
            for (block in text.textBlocks) {
                for (line in block.lines) {
                    lines.add(line.text)
                }
            }
            OcrResult(
                found = text.text.isNotBlank(),
                fullText = text.text,
                lines = lines,
            )
        } catch (e: Exception) {
            null
        }
    }
}
