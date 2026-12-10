package com.naphotoclean.app.domain.analyzer

/**
 * Default parameters for the on-device photo and video analysis pipeline.
 */
data class AnalyzerConfig(
    val thumbnailSizePx: Int = 224,
    val maxHammingDistanceForSimilar: Int = 10,
    val blurryLaplacianThreshold: Double = 80.0,
    val memeScoreThreshold: Int = 60,
    val heavyVideoMb: Int = 50,
    val shortVideoMaxMs: Long = 2_000L,
    val darkLuminanceThreshold: Double = 28.0
)
