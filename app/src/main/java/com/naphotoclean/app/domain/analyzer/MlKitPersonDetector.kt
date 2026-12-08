package com.naphotoclean.app.domain.analyzer

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.tasks.await
import java.io.Closeable

data class PersonDetectionResult(
    val hasPerson: Boolean,
    val faceCount: Int
)

/**
 * On-device ML Kit Face Detection in FAST mode to separate photos with people from photos without people.
 */
class MlKitPersonDetector : Closeable {

    private val detector: FaceDetector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.08f)
            .build()
        FaceDetection.getClient(options)
    }

    suspend fun detect(bitmap: Bitmap): PersonDetectionResult {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val faces = runCatching {
            detector.process(inputImage).await()
        }.getOrDefault(emptyList())

        return PersonDetectionResult(
            hasPerson = faces.isNotEmpty(),
            faceCount = faces.size
        )
    }

    override fun close() {
        runCatching { detector.close() }
    }
}
