package com.naphotoclean.app.domain.analyzer

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.io.Closeable

data class MemeSignals(
    val hasCameraExif: Boolean,
    val bucketName: String,
    val relativePath: String? = null,
    val width: Int,
    val height: Int,
    val wordCount: Int,
    val detectedText: String,
    val hasTopOrBottomTextBand: Boolean,
    val solidBackgroundRatio: Double
)

data class MemeDetectionResult(
    val isMeme: Boolean,
    val score: Int,
    val isDocument: Boolean = false
)

/**
 * Pure-Kotlin meme scoring and document/receipt classifier (100% JVM unit-testable).
 */
object MemeScorer {

    private val MEME_FOLDER_KEYWORDS = listOf(
        "whatsapp",
        "telegram",
        "download",
        "meme",
        "reddit",
        "twitter",
        "instagram",
        "facebook",
        "messenger",
        "pinterest"
    )

    private val DOCUMENT_EXCLUSION_KEYWORDS = listOf(
        "factura",
        "total",
        "eur",
        "€",
        "iban",
        "dni",
        "localizador",
        "entrada",
        "recibo",
        "ticket",
        "importe",
        "nif",
        "cif",
        "iva",
        "subtotal",
        "vencimiento",
        "boarding"
    )

    fun evaluate(signals: MemeSignals, threshold: Int = 60): MemeDetectionResult {
        val lowerText = signals.detectedText.lowercase()
        val hasDocumentKeyword = DOCUMENT_EXCLUSION_KEYWORDS.any { keyword ->
            if (keyword == "€") {
                lowerText.contains("€")
            } else {
                Regex("\\b${Regex.escape(keyword)}\\b").containsMatchIn(lowerText)
            }
        }

        val isDocument = (hasDocumentKeyword && signals.wordCount >= 4) ||
            signals.wordCount > 45 ||
            (signals.solidBackgroundRatio >= 0.72 && signals.wordCount >= 12)

        // Hard exclusion for obvious documents/receipts/dense text pages
        if (hasDocumentKeyword && signals.wordCount >= 4) {
            return MemeDetectionResult(isMeme = false, score = 10, isDocument = true)
        }
        if (signals.wordCount > 50) {
            return MemeDetectionResult(isMeme = false, score = 10, isDocument = true)
        }

        var score = 0

        // 1. EXIF metadata: memes almost never carry real camera lens/exposure EXIF
        score += if (!signals.hasCameraExif) 25 else -25

        // 2. Folder heuristic
        val folderSource = "${signals.bucketName} ${signals.relativePath.orEmpty()}".lowercase()
        if (MEME_FOLDER_KEYWORDS.any { folderSource.contains(it) }) {
            score += 20
        }

        // 3. Resolution heuristic (~400..1650 px typical of shared memes)
        val maxSide = maxOf(signals.width, signals.height)
        val minSide = minOf(signals.width, signals.height)
        if (maxSide in 350..1650 && minSide >= 250) {
            score += 15
        }

        // 4. Overlaid short horizontal text (3..25 words) + top/bottom band bonus
        when {
            signals.wordCount in 3..25 -> {
                score += 30
                if (signals.hasTopOrBottomTextBand) {
                    score += 15
                }
            }
            signals.wordCount in 1..2 && signals.hasTopOrBottomTextBand -> {
                score += 15
            }
            signals.wordCount in 26..35 -> {
                score += if (signals.hasTopOrBottomTextBand) 10 else 0
            }
            signals.wordCount > 35 -> {
                score -= 45
            }
        }

        // 5. Penalize uniform solid white/black backgrounds typical of receipts, invoices, or notes
        if (signals.solidBackgroundRatio >= 0.72 && signals.wordCount >= 8) {
            score -= 45
        }

        if (hasDocumentKeyword) {
            score -= 35
        }

        val clamped = score.coerceIn(0, 100)
        return MemeDetectionResult(
            isMeme = !isDocument && clamped >= threshold.coerceIn(1, 100),
            score = clamped,
            isDocument = isDocument
        )
    }

    /**
     * Estimates fraction of pixels that are near pure white (>= 242) or near pure black (<= 15).
     */
    fun computeSolidBackgroundRatio(grayPixels: IntArray): Double {
        if (grayPixels.isEmpty()) return 0.0
        var nearWhite = 0
        var nearBlack = 0
        for (g in grayPixels) {
            if (g >= 242) nearWhite++
            else if (g <= 15) nearBlack++
        }
        return maxOf(nearWhite, nearBlack).toDouble() / grayPixels.size.toDouble()
    }
}

/**
 * On-device Meme Detector combining ExifInterface, ML Kit Text Recognition (Latin),
 * solid-background analysis, and folder/resolution heuristics.
 */
class MemeDetector(
    private val contentResolver: ContentResolver
) : Closeable {

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun detect(
        contentUriString: String,
        bucketName: String,
        relativePath: String?,
        width: Int,
        height: Int,
        bitmap: Bitmap,
        threshold: Int = 60
    ): MemeDetectionResult {
        val hasCameraExif = readHasCameraExif(contentUriString)
        val solidRatio = computeBitmapSolidRatio(bitmap)

        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val ocrText = runCatching {
            recognizer.process(inputImage).await()
        }.getOrNull()

        val fullText = ocrText?.text.orEmpty()
        val words = fullText
            .split(Regex("\\s+"))
            .count { it.isNotBlank() }

        val bmpHeight = bitmap.height.coerceAtLeast(1)
        val hasTopOrBottomBand = ocrText?.textBlocks?.any { block ->
            val box = block.boundingBox ?: return@any false
            val blockWidth = box.width()
            val blockHeight = box.height().coerceAtLeast(1)
            val isHorizontal = blockWidth >= blockHeight
            val centerYFraction = box.centerY().toFloat() / bmpHeight.toFloat()
            val inTopOrBottomBand = centerYFraction <= 0.34f || centerYFraction >= 0.66f
            isHorizontal && inTopOrBottomBand
        } == true

        val signals = MemeSignals(
            hasCameraExif = hasCameraExif,
            bucketName = bucketName,
            relativePath = relativePath,
            width = width.takeIf { it > 0 } ?: bitmap.width,
            height = height.takeIf { it > 0 } ?: bitmap.height,
            wordCount = words,
            detectedText = fullText,
            hasTopOrBottomTextBand = hasTopOrBottomBand,
            solidBackgroundRatio = solidRatio
        )

        return MemeScorer.evaluate(signals, threshold)
    }

    private fun readHasCameraExif(contentUriString: String): Boolean {
        return runCatching {
            contentResolver.openInputStream(Uri.parse(contentUriString))?.use { stream ->
                val exif = ExifInterface(stream)
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                val exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                val fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                !model.isNullOrBlank() ||
                    !make.isNullOrBlank() ||
                    !exposure.isNullOrBlank() ||
                    !fNumber.isNullOrBlank()
            } ?: false
        }.getOrDefault(false)
    }

    private fun computeBitmapSolidRatio(bitmap: Bitmap): Double {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return 0.0
        val step = (maxOf(w, h) / 64).coerceAtLeast(1)
        val sampled = ArrayList<Int>((w / step + 1) * (h / step + 1))
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bitmap.getPixel(x, y)
                val gray = (299 * Color.red(p) + 587 * Color.green(p) + 114 * Color.blue(p)) / 1000
                sampled.add(gray)
                x += step
            }
            y += step
        }
        return MemeScorer.computeSolidBackgroundRatio(sampled.toIntArray())
    }

    override fun close() {
        runCatching { recognizer.close() }
    }
}
