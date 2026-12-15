package com.bitdesal.tabala.files

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.error.AppException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.CRC32
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ImagePipelineTest {

    private val pipeline = ImagePipeline()

    @Test
    fun `rejects crafted PNG header claiming more than 64 MP with 413 file_too_large without OOM`() = runBlocking {
        val tempDir = Files.createTempDirectory("img-pipe-64mp-")
        try {
            val craftedPng = tempDir.resolve("huge.png")
            // 10000 x 7000 = 70,000,000 pixels (> 64 MP) in a tiny ~57-byte PNG header
            Files.write(craftedPng, buildCraftedPngHeader(width = 10_000, height = 7_000))

            val ex = assertFailsWith<AppException> {
                pipeline.process(craftedPng, DetectedFileType.PNG, tempDir)
            }
            assertEquals(HttpStatusCode.PayloadTooLarge, ex.httpStatus)
            assertEquals(ErrorCodes.FILE_TOO_LARGE, ex.errorCode)
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `resizes 3000x1500 image to 2000x1000 main file and 400x200 thumbnail`() = runBlocking {
        val tempDir = Files.createTempDirectory("img-pipe-resize-")
        try {
            val sourcePng = tempDir.resolve("source.png")
            writeSolidImage(sourcePng, width = 3_000, height = 1_500, format = "png", withAlpha = false)

            val result = pipeline.process(sourcePng, DetectedFileType.PNG, tempDir)

            assertEquals(2_000, result.mainWidth)
            assertEquals(1_000, result.mainHeight)
            assertEquals(400, result.thumbWidth)
            assertEquals(200, result.thumbHeight)
            assertEquals("image/png", result.contentType)
            assertTrue(result.mainSizeBytes > 0)
            assertTrue(result.thumbSizeBytes > 0)

            val decodedMain = ImageIO.read(result.mainPath.toFile())
            val decodedThumb = ImageIO.read(result.thumbPath.toFile())
            assertEquals(2_000, decodedMain.width)
            assertEquals(1_000, decodedMain.height)
            assertEquals(400, decodedThumb.width)
            assertEquals(200, decodedThumb.height)
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `does not upscale images smaller than 400px`() = runBlocking {
        val tempDir = Files.createTempDirectory("img-pipe-small-")
        try {
            val sourceJpg = tempDir.resolve("small.jpg")
            writeSolidImage(sourceJpg, width = 240, height = 120, format = "jpg", withAlpha = false)

            val result = pipeline.process(sourceJpg, DetectedFileType.JPEG, tempDir)

            assertEquals(240, result.mainWidth)
            assertEquals(120, result.mainHeight)
            assertEquals(240, result.thumbWidth)
            assertEquals(120, result.thumbHeight)
            assertEquals("image/jpeg", result.contentType)
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `decodes valid WebP image via TwelveMonkeys and produces main and thumbnail`() = runBlocking {
        val tempDir = Files.createTempDirectory("img-pipe-webp-")
        try {
            val sourceWebp = tempDir.resolve("sample.webp")
            Files.write(sourceWebp, minimalLossless1x1Webp())

            val result = pipeline.process(sourceWebp, DetectedFileType.WEBP, tempDir)

            assertEquals(1, result.mainWidth)
            assertEquals(1, result.mainHeight)
            assertEquals(1, result.thumbWidth)
            assertEquals(1, result.thumbHeight)
            assertTrue(Files.exists(result.mainPath))
            assertTrue(Files.exists(result.thumbPath))
            assertTrue(result.contentType == "image/png" || result.contentType == "image/jpeg")
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `rejects corrupted image bytes with 415 unsupported_media_type`() = runBlocking {
        val tempDir = Files.createTempDirectory("img-pipe-corrupt-")
        try {
            val corruptJpeg = tempDir.resolve("corrupt.jpg")
            Files.write(corruptJpeg, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x00, 0x01))

            val ex = assertFailsWith<AppException> {
                pipeline.process(corruptJpeg, DetectedFileType.JPEG, tempDir)
            }
            assertEquals(HttpStatusCode.UnsupportedMediaType, ex.httpStatus)
            assertEquals(ErrorCodes.UNSUPPORTED_MEDIA_TYPE, ex.errorCode)
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `processes multiple concurrent uploads cleanly under semaphore`() = runBlocking {
        val tempDir = Files.createTempDirectory("img-pipe-concurrent-")
        try {
            val sourcePng = tempDir.resolve("src.png")
            writeSolidImage(sourcePng, width = 800, height = 600, format = "png", withAlpha = true)

            val results = (1..6).map {
                async {
                    pipeline.process(sourcePng, DetectedFileType.PNG, tempDir)
                }
            }.awaitAll()

            assertEquals(6, results.size)
            results.forEach { r ->
                assertEquals(800, r.mainWidth)
                assertEquals(600, r.mainHeight)
                assertEquals(400, r.thumbWidth)
                assertEquals(300, r.thumbHeight)
            }
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    private fun writeSolidImage(
        path: Path,
        width: Int,
        height: Int,
        format: String,
        withAlpha: Boolean,
    ) {
        val type = if (withAlpha) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
        val img = BufferedImage(width, height, type)
        val g = img.createGraphics()
        try {
            g.color = Color(0xBB, 0x20, 0x29)
            g.fillRect(0, 0, width, height)
        } finally {
            g.dispose()
        }
        ImageIO.write(img, format, path.toFile())
        img.flush()
    }

    /**
     * Minimal valid PNG containing only signature + IHDR + IEND so ImageReader parses
     * width and height from the header without needing gigabytes of pixel data.
     */
    private fun buildCraftedPngHeader(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))

        val ihdrData = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { dos ->
                dos.writeInt(width)
                dos.writeInt(height)
                dos.writeByte(8) // bit depth
                dos.writeByte(2) // color type RGB
                dos.writeByte(0) // compression
                dos.writeByte(0) // filter
                dos.writeByte(0) // interlace
            }
        }.toByteArray()
        writePngChunk(out, "IHDR", ihdrData)
        writePngChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value
        DataOutputStream(out).apply {
            writeInt(data.size)
            write(typeBytes)
            write(data)
            writeInt(crc.toInt())
        }
    }

    /**
     * Valid 1x1 lossless VP8L WebP image (38 bytes).
     */
    private fun minimalLossless1x1Webp(): ByteArray = byteArrayOf(
        0x52, 0x49, 0x46, 0x46, // RIFF
        0x1E, 0x00, 0x00, 0x00, // file size - 8 = 30
        0x57, 0x45, 0x42, 0x50, // WEBP
        0x56, 0x50, 0x38, 0x4C, // VP8L
        0x11, 0x00, 0x00, 0x00, // chunk size = 17
        0x2F, 0x00, 0x00, 0x00, // signature 0x2F + width=1, height=1, alpha=0, version=0
        0x00, 0x88.toByte(), 0x88.toByte(), 0xFE.toByte(),
        0x0F, 0xFF.toByte(), 0x07, 0x10,
        0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, // padding byte for odd chunk length
    )
}
