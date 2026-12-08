package com.naphotoclean.app.domain.analyzer

import com.naphotoclean.app.data.mediastore.PhotoItem

/**
 * Fast auxiliary heuristics for classifying screenshots and blurry photos.
 */
object PhotoClassifier {

    fun isScreenshot(photo: PhotoItem): Boolean {
        val bucket = photo.bucketName.lowercase()
        val name = photo.displayName.lowercase()
        val path = photo.relativePath?.lowercase().orEmpty()
        return bucket.contains("screenshot") ||
            bucket.contains("captura") ||
            path.contains("screenshots") ||
            name.startsWith("screenshot_") ||
            name.startsWith("screenshot")
    }

    fun isBlurry(sharpnessScore: Double, config: AnalyzerConfig): Boolean {
        return sharpnessScore < config.blurryLaplacianThreshold
    }
}
