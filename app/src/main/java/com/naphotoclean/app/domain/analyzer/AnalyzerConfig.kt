package com.naphotoclean.app.domain.analyzer

/**
 * Default parameters for the on-device photo analysis pipeline.
 */
data class AnalyzerConfig(
    val thumbnailSizePx: Int = 224,
    val maxHammingDistanceForSimilar: Int = 10,
    val blurryLaplacianThreshold: Double = 80.0,
    val memeScoreThreshold: Int = 60
)
