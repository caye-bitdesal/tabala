package com.bitdesal.tabala.files

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.error.AppException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageReader
import javax.imageio.ImageWriteParam
import javax.imageio.stream.ImageInputStream
import kotlin.math.max
import kotlin.math.roundToInt

const val MAX_IMAGE_PIXELS = 64_000_000L
const val MAX_MAIN_IMAGE_EDGE = 2_000
const val MAX_THUMB_IMAGE_EDGE = 400
private const val MAX_CONCURRENT_IMAGE_JOBS = 2
private const val JPEG_COMPRESSION_QUALITY = 0.85f

data class ProcessedImage(
    val mainPath: Path,
    val thumbPath: Path,
    val contentType: String,
    val extension: String,
    val mainWidth: Int,
    val mainHeight: Int,
    val thumbWidth: Int,
    val thumbHeight: Int,
    val mainSizeBytes: Long,
    val thumbSizeBytes: Long,
)

private enum class OutputImageFormat(
    val imageIoFormat: String,
    val mimeType: String,
    val extension: String,
    val supportsAlpha: Boolean,
) {
    JPEG("jpg", "image/jpeg", "jpg", supportsAlpha = false),
    PNG("png", "image/png", "png", supportsAlpha = true),
}

/**
 * Memory-safe JVM image processing pipeline designed for `-Xmx256m`:
 * - Probes header dimensions via [ImageReader] before decoding any pixels (> 64 MP → 413).
 * - Runs decoding/resizing strictly on [ioDispatcher] bounded by a concurrency [Semaphore].
 * - Resizes the main image to at most 2000 px on the longest side and generates a ≤ 400 px thumbnail.
 */
class ImagePipeline(
    maxConcurrentJobs: Int = MAX_CONCURRENT_IMAGE_JOBS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val semaphore = Semaphore(permits = maxConcurrentJobs)

    suspend fun process(
        sourcePath: Path,
        detectedType: DetectedFileType,
        outputDir: Path,
    ): ProcessedImage {
        require(detectedType.isImage) { "ImagePipeline only accepts image types, got $detectedType" }
        return semaphore.withPermit {
            withContext(ioDispatcher) {
                processBlocking(sourcePath, detectedType, outputDir)
            }
        }
    }

    private fun processBlocking(
        sourcePath: Path,
        detectedType: DetectedFileType,
        outputDir: Path,
    ): ProcessedImage {
        val sourceImage = decodeWithDimensionGuard(sourcePath, detectedType)
        var mainPath: Path? = null
        var thumbPath: Path? = null
        try {
            val outputFormat = selectOutputFormat(detectedType, sourceImage.colorModel.hasAlpha())
            val (mainW, mainH) = calculateTargetDimensions(
                width = sourceImage.width,
                height = sourceImage.height,
                maxEdge = MAX_MAIN_IMAGE_EDGE,
            )
            val mainImage = renderScaled(sourceImage, mainW, mainH, outputFormat)
            sourceImage.flush()

            val (thumbW, thumbH) = calculateTargetDimensions(
                width = mainW,
                height = mainH,
                maxEdge = MAX_THUMB_IMAGE_EDGE,
            )
            val thumbImage = try {
                renderScaled(mainImage, thumbW, thumbH, outputFormat)
            } catch (e: Throwable) {
                mainImage.flush()
                throw e
            }

            try {
                Files.createDirectories(outputDir)
                mainPath = Files.createTempFile(outputDir, "img-main-", ".${outputFormat.extension}")
                writeImage(mainImage, outputFormat, mainPath)
            } finally {
                mainImage.flush()
            }

            try {
                thumbPath = Files.createTempFile(outputDir, "img-thumb-", ".${outputFormat.extension}")
                writeImage(thumbImage, outputFormat, thumbPath)
            } finally {
                thumbImage.flush()
            }

            return ProcessedImage(
                mainPath = mainPath,
                thumbPath = thumbPath,
                contentType = outputFormat.mimeType,
                extension = outputFormat.extension,
                mainWidth = mainW,
                mainHeight = mainH,
                thumbWidth = thumbW,
                thumbHeight = thumbH,
                mainSizeBytes = Files.size(mainPath),
                thumbSizeBytes = Files.size(thumbPath),
            )
        } catch (e: Throwable) {
            mainPath?.let { runCatching { Files.deleteIfExists(it) } }
            thumbPath?.let { runCatching { Files.deleteIfExists(it) } }
            throw e
        }
    }

    private fun decodeWithDimensionGuard(
        sourcePath: Path,
        detectedType: DetectedFileType,
    ): BufferedImage {
        val imageInputStream: ImageInputStream = try {
            ImageIO.createImageInputStream(sourcePath.toFile())
        } catch (_: IOException) {
            throw invalidImageException()
        } ?: throw invalidImageException()

        imageInputStream.use { stream ->
            val reader = findReader(stream, detectedType) ?: throw invalidImageException()
            try {
                reader.setInput(stream, /* seekForwardOnly = */ true, /* ignoreMetadata = */ true)
                val width = readDimensionSafely { reader.getWidth(0) }
                val height = readDimensionSafely { reader.getHeight(0) }
                if (width <= 0 || height <= 0) {
                    throw invalidImageException()
                }
                val totalPixels = width.toLong() * height.toLong()
                if (totalPixels > MAX_IMAGE_PIXELS) {
                    throw AppException(
                        httpStatus = HttpStatusCode.PayloadTooLarge,
                        errorCode = ErrorCodes.FILE_TOO_LARGE,
                        message = "Image resolution exceeds the maximum allowed 64 megapixels.",
                    )
                }
                return try {
                    reader.read(0) ?: throw invalidImageException()
                } catch (e: AppException) {
                    throw e
                } catch (_: Exception) {
                    throw invalidImageException()
                }
            } finally {
                reader.dispose()
            }
        }
    }

    private fun findReader(stream: ImageInputStream, detectedType: DetectedFileType): ImageReader? {
        val byStream = ImageIO.getImageReaders(stream)
        if (byStream.hasNext()) return byStream.next()
        val byMime = ImageIO.getImageReadersByMIMEType(detectedType.mimeType)
        return if (byMime.hasNext()) byMime.next() else null
    }

    private fun readDimensionSafely(block: () -> Int): Int = try {
        block()
    } catch (e: AppException) {
        throw e
    } catch (_: Exception) {
        throw invalidImageException()
    }

    private fun selectOutputFormat(detectedType: DetectedFileType, hasAlpha: Boolean): OutputImageFormat =
        when (detectedType) {
            DetectedFileType.JPEG -> OutputImageFormat.JPEG
            DetectedFileType.PNG -> OutputImageFormat.PNG
            DetectedFileType.WEBP -> if (hasAlpha) OutputImageFormat.PNG else OutputImageFormat.JPEG
            else -> OutputImageFormat.PNG
        }

    private fun renderScaled(
        source: BufferedImage,
        targetWidth: Int,
        targetHeight: Int,
        format: OutputImageFormat,
    ): BufferedImage {
        val imageType = if (format.supportsAlpha && source.colorModel.hasAlpha()) {
            BufferedImage.TYPE_INT_ARGB
        } else {
            BufferedImage.TYPE_INT_RGB
        }
        val target = BufferedImage(targetWidth, targetHeight, imageType)
        val graphics = target.createGraphics()
        try {
            if (imageType == BufferedImage.TYPE_INT_RGB) {
                graphics.color = Color.WHITE
                graphics.fillRect(0, 0, targetWidth, targetHeight)
            }
            graphics.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC,
            )
            graphics.setRenderingHint(
                RenderingHints.KEY_RENDERING,
                RenderingHints.VALUE_RENDER_QUALITY,
            )
            graphics.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON,
            )
            graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null)
        } finally {
            graphics.dispose()
        }
        return target
    }

    private fun writeImage(
        image: BufferedImage,
        format: OutputImageFormat,
        destination: Path,
    ) {
        val writers = ImageIO.getImageWritersByFormatName(format.imageIoFormat)
        check(writers.hasNext()) { "No ImageIO writer registered for format ${format.imageIoFormat}" }
        val writer = writers.next()
        try {
            ImageIO.createImageOutputStream(destination.toFile()).use { output ->
                checkNotNull(output) { "Could not open image output stream for $destination" }
                writer.output = output
                val writeParam = writer.defaultWriteParam
                if (format == OutputImageFormat.JPEG && writeParam.canWriteCompressed()) {
                    writeParam.compressionMode = ImageWriteParam.MODE_EXPLICIT
                    writeParam.compressionQuality = JPEG_COMPRESSION_QUALITY
                }
                writer.write(null, IIOImage(image, null, null), writeParam)
            }
        } finally {
            writer.dispose()
        }
    }

    private fun invalidImageException(): AppException = AppException(
        httpStatus = HttpStatusCode.UnsupportedMediaType,
        errorCode = ErrorCodes.UNSUPPORTED_MEDIA_TYPE,
        message = "Invalid or unreadable image file.",
    )

    companion object {
        internal fun calculateTargetDimensions(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
            val longest = max(width, height)
            if (longest <= maxEdge) {
                return width to height
            }
            val scale = maxEdge.toDouble() / longest.toDouble()
            val targetW = (width * scale).roundToInt().coerceIn(1, maxEdge)
            val targetH = (height * scale).roundToInt().coerceIn(1, maxEdge)
            return targetW to targetH
        }
    }
}
