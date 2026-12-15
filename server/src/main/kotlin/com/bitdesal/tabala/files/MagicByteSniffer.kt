package com.bitdesal.tabala.files

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.error.AppException
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

private const val HEADER_PROBE_BYTES = 16
private const val MAX_ODF_MIMETYPE_BYTES = 256
private const val MAX_ZIP_ENTRIES_SCAN = 10_000

private const val ODF_MIMETYPE_ENTRY = "mimetype"
private const val OOXML_WORD_ENTRY = "word/document.xml"
private const val OOXML_EXCEL_ENTRY = "xl/workbook.xml"

private val JPEG_MAGIC = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
private val PNG_MAGIC = byteArrayOf(
    0x89.toByte(),
    0x50,
    0x4E,
    0x47,
    0x0D,
    0x0A,
    0x1A,
    0x0A,
)
private val RIFF_MAGIC = byteArrayOf(0x52, 0x49, 0x46, 0x46)
private val WEBP_MAGIC = byteArrayOf(0x57, 0x45, 0x42, 0x50)
private val PDF_MAGIC = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D)
private val ZIP_LOCAL_HEADER_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

enum class DetectedFileType(
    val mimeType: String,
    val extension: String,
    val isImage: Boolean,
) {
    JPEG("image/jpeg", "jpg", isImage = true),
    PNG("image/png", "png", isImage = true),
    WEBP("image/webp", "webp", isImage = true),
    PDF("application/pdf", "pdf", isImage = false),
    DOCX(
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "docx",
        isImage = false,
    ),
    XLSX(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "xlsx",
        isImage = false,
    ),
    ODT("application/vnd.oasis.opendocument.text", "odt", isImage = false),
    ODS("application/vnd.oasis.opendocument.spreadsheet", "ods", isImage = false),
    ;

    companion object {
        val IMAGE_TYPES: Set<DetectedFileType> = setOf(JPEG, PNG, WEBP)
        val DOCUMENT_TYPES: Set<DetectedFileType> = entries.toSet()
    }
}

/**
 * Inspects raw file content bytes (magic headers and safe ZIP structure for OOXML/ODF)
 * without trusting client-supplied filenames or `Content-Type` headers.
 */
object MagicByteSniffer {

    fun sniff(path: Path): DetectedFileType? {
        val header = readHeader(path) ?: return null
        return sniffHeader(header) ?: if (isZipHeader(header)) inspectZipPath(path) else null
    }

    fun sniff(bytes: ByteArray): DetectedFileType? {
        if (bytes.isEmpty()) return null
        return sniffHeader(bytes) ?: if (isZipHeader(bytes)) inspectZipBytes(bytes) else null
    }

    fun sniffOrThrow(
        path: Path,
        allowed: Set<DetectedFileType>,
    ): DetectedFileType {
        val detected = sniff(path)
        if (detected == null || detected !in allowed) {
            throw unsupportedMediaTypeException()
        }
        return detected
    }

    fun sniffOrThrow(
        bytes: ByteArray,
        allowed: Set<DetectedFileType>,
    ): DetectedFileType {
        val detected = sniff(bytes)
        if (detected == null || detected !in allowed) {
            throw unsupportedMediaTypeException()
        }
        return detected
    }

    private fun unsupportedMediaTypeException(): AppException = AppException(
        httpStatus = HttpStatusCode.UnsupportedMediaType,
        errorCode = ErrorCodes.UNSUPPORTED_MEDIA_TYPE,
        message = "Unsupported file media type.",
    )

    private fun readHeader(path: Path): ByteArray? {
        val buffer = ByteArray(HEADER_PROBE_BYTES)
        val bytesRead = Files.newInputStream(path).use { input ->
            readUpTo(input, buffer)
        }
        if (bytesRead <= 0) return null
        return if (bytesRead == buffer.size) buffer else buffer.copyOf(bytesRead)
    }

    private fun sniffHeader(header: ByteArray): DetectedFileType? = when {
        startsWith(header, JPEG_MAGIC) -> DetectedFileType.JPEG
        startsWith(header, PNG_MAGIC) -> DetectedFileType.PNG
        isWebpHeader(header) -> DetectedFileType.WEBP
        startsWith(header, PDF_MAGIC) -> DetectedFileType.PDF
        else -> null
    }

    private fun isWebpHeader(header: ByteArray): Boolean =
        header.size >= 12 &&
            matchesAt(header, 0, RIFF_MAGIC) &&
            matchesAt(header, 8, WEBP_MAGIC)

    private fun isZipHeader(header: ByteArray): Boolean =
        startsWith(header, ZIP_LOCAL_HEADER_MAGIC)

    private fun inspectZipPath(path: Path): DetectedFileType? = try {
        ZipFile(path.toFile()).use { zip ->
            val odfEntry = zip.getEntry(ODF_MIMETYPE_ENTRY)
            if (odfEntry != null && !odfEntry.isDirectory) {
                val mimeText = zip.getInputStream(odfEntry).use { readBoundedAscii(it) }
                return odfTypeFromMimetype(mimeText)
            }
            val hasWord = zip.getEntry(OOXML_WORD_ENTRY)?.let { !it.isDirectory } == true
            val hasExcel = zip.getEntry(OOXML_EXCEL_ENTRY)?.let { !it.isDirectory } == true
            ooxmlType(hasWord, hasExcel)
        }
    } catch (_: Exception) {
        null
    }

    private fun inspectZipBytes(bytes: ByteArray): DetectedFileType? = try {
        var hasWord = false
        var hasExcel = false
        var odfMimetype: String? = null
        var entriesSeen = 0

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (entriesSeen < MAX_ZIP_ENTRIES_SCAN) {
                val entry = zis.nextEntry ?: break
                entriesSeen++
                if (!entry.isDirectory) {
                    when (entry.name) {
                        ODF_MIMETYPE_ENTRY -> {
                            odfMimetype = readBoundedAscii(zis)
                        }
                        OOXML_WORD_ENTRY -> hasWord = true
                        OOXML_EXCEL_ENTRY -> hasExcel = true
                    }
                }
                zis.closeEntry()
            }
        }

        if (odfMimetype != null) {
            odfTypeFromMimetype(odfMimetype)
        } else {
            ooxmlType(hasWord, hasExcel)
        }
    } catch (_: Exception) {
        null
    }

    private fun odfTypeFromMimetype(raw: String?): DetectedFileType? = when (raw?.trim()) {
        DetectedFileType.ODT.mimeType -> DetectedFileType.ODT
        DetectedFileType.ODS.mimeType -> DetectedFileType.ODS
        else -> null
    }

    private fun ooxmlType(hasWord: Boolean, hasExcel: Boolean): DetectedFileType? = when {
        hasWord && !hasExcel -> DetectedFileType.DOCX
        hasExcel && !hasWord -> DetectedFileType.XLSX
        else -> null
    }

    private fun readBoundedAscii(input: InputStream): String? {
        val buf = ByteArray(MAX_ODF_MIMETYPE_BYTES + 1)
        val count = readUpTo(input, buf)
        if (count <= 0 || count > MAX_ODF_MIMETYPE_BYTES) return null
        return String(buf, 0, count, Charsets.US_ASCII)
    }

    private fun readUpTo(input: InputStream, target: ByteArray): Int {
        var total = 0
        while (total < target.size) {
            val read = input.read(target, total, target.size - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean =
        matchesAt(data, 0, prefix)

    private fun matchesAt(data: ByteArray, offset: Int, expected: ByteArray): Boolean {
        if (data.size < offset + expected.size) return false
        for (i in expected.indices) {
            if (data[offset + i] != expected[i]) return false
        }
        return true
    }
}
