package com.naphotoclean.app.domain.analyzer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemeScorerTest {

    @Test
    fun `detects typical WhatsApp meme without EXIF and with short top-bottom text`() {
        val signals = MemeSignals(
            hasCameraExif = false,
            bucketName = "WhatsApp Images",
            width = 1080,
            height = 1080,
            wordCount = 9,
            detectedText = "CUANDO COMPILA A LA PRIMERA SIN UN SOLO ERROR",
            hasTopOrBottomTextBand = true,
            solidBackgroundRatio = 0.12
        )

        val result = MemeScorer.evaluate(signals, threshold = 60)
        assertTrue("Expected meme=true, got score=${result.score}", result.isMeme)
        assertTrue("Expected high score >= 80, got ${result.score}", result.score >= 80)
    }

    @Test
    fun `rejects real camera photo with EXIF metadata`() {
        val signals = MemeSignals(
            hasCameraExif = true,
            bucketName = "Camera",
            width = 4032,
            height = 3024,
            wordCount = 4,
            detectedText = "RESTAURANTE LA PLAYA",
            hasTopOrBottomTextBand = false,
            solidBackgroundRatio = 0.05
        )

        val result = MemeScorer.evaluate(signals, threshold = 60)
        assertFalse("Camera photo should not be classified as meme (score=${result.score})", result.isMeme)
    }

    @Test
    fun `excludes invoice or receipt with document keywords`() {
        val signals = MemeSignals(
            hasCameraExif = false,
            bucketName = "WhatsApp Images",
            width = 900,
            height = 1200,
            wordCount = 12,
            detectedText = "FACTURA 2026 TOTAL IMPORTE 45,90 € IBAN ES12",
            hasTopOrBottomTextBand = true,
            solidBackgroundRatio = 0.80
        )

        val result = MemeScorer.evaluate(signals, threshold = 60)
        assertFalse("Invoice should be excluded as meme (score=${result.score})", result.isMeme)
        assertTrue("Expected low score <= 20, got ${result.score}", result.score <= 20)
    }

    @Test
    fun `excludes dense text page with over 35 words and white background`() {
        val longText = (1..42).joinToString(" ") { "palabra$it" }
        val signals = MemeSignals(
            hasCameraExif = false,
            bucketName = "Download",
            width = 1080,
            height = 1400,
            wordCount = 42,
            detectedText = longText,
            hasTopOrBottomTextBand = true,
            solidBackgroundRatio = 0.85
        )

        val result = MemeScorer.evaluate(signals, threshold = 60)
        assertFalse("Dense document should not be meme (score=${result.score})", result.isMeme)
    }

    @Test
    fun `respects configurable sensitivity threshold`() {
        val borderline = MemeSignals(
            hasCameraExif = false,
            bucketName = "WhatsApp Images",
            width = 1080,
            height = 1080,
            wordCount = 0,
            detectedText = "",
            hasTopOrBottomTextBand = false,
            solidBackgroundRatio = 0.1
        )
        // Score = 25 (no exif) + 20 (WhatsApp) + 15 (resolution) = 60
        assertTrue(MemeScorer.evaluate(borderline, threshold = 60).isMeme)
        assertFalse(MemeScorer.evaluate(borderline, threshold = 75).isMeme)
    }
}
