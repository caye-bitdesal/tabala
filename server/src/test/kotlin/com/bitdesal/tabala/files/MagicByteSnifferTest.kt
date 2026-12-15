package com.bitdesal.tabala.files

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.error.AppException
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MagicByteSnifferTest {

    @Test
    fun `registers WebP ImageIO reader from TwelveMonkeys`() {
        val readers = ImageIO.getImageReadersByMIMEType("image/webp")
        assertTrue(readers.hasNext(), "Expected a registered ImageIO reader for image/webp")
    }

    @Test
    fun `detects real JPEG, PNG, WebP, and PDF headers`() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val png = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D,
        )
        val webp = "RIFF\u0024\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1)
        val pdf = "%PDF-1.7\n1 0 obj\n".toByteArray(Charsets.US_ASCII)

        assertDetectedBothWays(jpeg, DetectedFileType.JPEG, DetectedFileType.IMAGE_TYPES)
        assertDetectedBothWays(png, DetectedFileType.PNG, DetectedFileType.IMAGE_TYPES)
        assertDetectedBothWays(webp, DetectedFileType.WEBP, DetectedFileType.IMAGE_TYPES)
        assertDetectedBothWays(pdf, DetectedFileType.PDF, DetectedFileType.DOCUMENT_TYPES)
    }

    @Test
    fun `detects OOXML docx and xlsx and ODF odt and ods archives`() {
        val docx = buildZip(
            "[Content_Types].xml" to "<Types/>",
            "word/document.xml" to "<w:document/>",
        )
        val xlsx = buildZip(
            "[Content_Types].xml" to "<Types/>",
            "xl/workbook.xml" to "<workbook/>",
        )
        val odt = buildZip(
            "mimetype" to "application/vnd.oasis.opendocument.text",
            "content.xml" to "<office:document-content/>",
        )
        val ods = buildZip(
            "mimetype" to "application/vnd.oasis.opendocument.spreadsheet",
            "content.xml" to "<office:document-content/>",
        )

        assertDetectedBothWays(docx, DetectedFileType.DOCX, DetectedFileType.DOCUMENT_TYPES)
        assertDetectedBothWays(xlsx, DetectedFileType.XLSX, DetectedFileType.DOCUMENT_TYPES)
        assertDetectedBothWays(odt, DetectedFileType.ODT, DetectedFileType.DOCUMENT_TYPES)
        assertDetectedBothWays(ods, DetectedFileType.ODS, DetectedFileType.DOCUMENT_TYPES)
    }

    @Test
    fun `rejects disguised text, HTML, SVG, EXE, WAV, and generic ZIP with 415 unsupported_media_type`() {
        val disguisedSamples = listOf(
            "plain text pretending to be jpg".toByteArray(),
            "<!DOCTYPE html><html><script>alert(1)</script></html>".toByteArray(),
            "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".toByteArray(),
            byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00, 0x03, 0x00), // PE/EXE MZ header
            byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01), // ELF binary
            "RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray(Charsets.ISO_8859_1), // RIFF WAV, not WebP
            "GIF89a\u0001\u0000\u0001\u0000".toByteArray(Charsets.ISO_8859_1),
            buildZip("hello.txt" to "not an office doc"),
            buildZip("mimetype" to "application/zip"),
            buildZip("word/document.xml" to "<w/>", "xl/workbook.xml" to "<x/>"), // ambiguous
            ByteArray(0),
        )

        for (sample in disguisedSamples) {
            assertNull(MagicByteSniffer.sniff(sample))
            val temp = Files.createTempFile("sniffer-bad-", ".jpg")
            try {
                Files.write(temp, sample)
                assertNull(MagicByteSniffer.sniff(temp))
                val ex = assertFailsWith<AppException> {
                    MagicByteSniffer.sniffOrThrow(temp, DetectedFileType.DOCUMENT_TYPES)
                }
                assertEquals(HttpStatusCode.UnsupportedMediaType, ex.httpStatus)
                assertEquals(ErrorCodes.UNSUPPORTED_MEDIA_TYPE, ex.errorCode)
            } finally {
                Files.deleteIfExists(temp)
            }
        }
    }

    @Test
    fun `rejects PDF when only image types are allowed`() {
        val pdf = "%PDF-1.7\n".toByteArray(Charsets.US_ASCII)
        val ex = assertFailsWith<AppException> {
            MagicByteSniffer.sniffOrThrow(pdf, DetectedFileType.IMAGE_TYPES)
        }
        assertEquals(HttpStatusCode.UnsupportedMediaType, ex.httpStatus)
        assertEquals(ErrorCodes.UNSUPPORTED_MEDIA_TYPE, ex.errorCode)
    }

    private fun assertDetectedBothWays(
        bytes: ByteArray,
        expected: DetectedFileType,
        allowed: Set<DetectedFileType>,
    ) {
        assertEquals(expected, MagicByteSniffer.sniff(bytes))
        assertEquals(expected, MagicByteSniffer.sniffOrThrow(bytes, allowed))
        val temp = Files.createTempFile("sniffer-ok-", ".bin")
        try {
            Files.write(temp, bytes)
            assertEquals(expected, MagicByteSniffer.sniff(temp))
            assertEquals(expected, MagicByteSniffer.sniffOrThrow(temp, allowed))
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private fun buildZip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
