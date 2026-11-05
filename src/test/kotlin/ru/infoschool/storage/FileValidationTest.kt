package ru.infoschool.storage

import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileValidationTest {
    @Test
    fun `accepts Excel Word and text files attached to questions`() {
        val formats = mapOf(
            "xls" to "application/vnd.ms-excel",
            "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "xlsm" to "application/vnd.ms-excel.sheet.macroEnabled.12",
            "xlsb" to "application/vnd.ms-excel.sheet.binary.macroEnabled.12",
            "xlt" to "application/vnd.ms-excel.template",
            "xltx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.template",
            "xltm" to "application/vnd.ms-excel.template.macroEnabled.12",
            "xla" to "application/vnd.ms-excel",
            "xlam" to "application/vnd.ms-excel.addin.macroEnabled.12",
            "csv" to "text/csv",
            "tsv" to "text/tab-separated-values",
            "ods" to "application/vnd.oasis.opendocument.spreadsheet",
            "odp" to "application/vnd.oasis.opendocument.presentation",
            "doc" to "application/msword",
            "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "docm" to "application/vnd.ms-word.document.macroEnabled.12",
            "dot" to "application/msword",
            "dotx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.template",
            "dotm" to "application/vnd.ms-word.template.macroEnabled.12",
            "rtf" to "application/rtf",
            "odt" to "application/vnd.oasis.opendocument.text",
            "txt" to "text/plain",
        )
        formats.forEach { (extension, expectedType) ->
            val fileName = "Задание.$extension"
            assertEquals(expectedType, FileValidation.homeworkAttachmentContentType(fileName, "application/octet-stream"))
            assertNull(FileValidation.checkHomeworkAttachment(fileName, "application/octet-stream", 1024, 2048))
        }
        assertEquals("text/plain", FileValidation.homeworkAttachmentContentType("ANSWER.TXT", null))
    }

    @Test
    fun `question attachment validation keeps old formats and rejects unknown ones`() {
        assertNull(FileValidation.checkHomeworkAttachment("diagram.png", "image/png", 1024, 2048))
        assertNull(FileValidation.checkHomeworkAttachment("lecture.pdf", "application/pdf", 1024, 2048))
        assertEquals(
            "Недопустимый формат файла: program.exe",
            FileValidation.checkHomeworkAttachment("program.exe", "application/octet-stream", 1024, 2048),
        )
        assertEquals(
            "Файл превышает максимальный размер 1 МБ",
            FileValidation.checkHomeworkAttachment("table.xlsx", null, 1024 * 1024 + 1L, 1),
        )
    }

    @Test
    fun `accepts supported image signatures`() {
        assertNull(FileValidation.checkImageSignature("image/png", bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertNull(FileValidation.checkImageSignature("image/jpeg", bytes(0xFF, 0xD8, 0xFF, 0x00)))
        assertNull(FileValidation.checkImageSignature("image/gif", ByteArrayInputStream("GIF89a-data".encodeToByteArray())))
        assertNull(FileValidation.checkImageSignature("image/webp", ByteArrayInputStream("RIFF0000WEBP".encodeToByteArray())))
    }

    @Test
    fun `rejects spoofed mime type`() {
        assertEquals(
            "Содержимое файла не соответствует формату изображения",
            FileValidation.checkImageSignature("image/png", ByteArrayInputStream("not an image".encodeToByteArray())),
        )
    }

    @Test
    fun `student solution files allow code and office documents but reject executable extensions`() {
        assertNull(FileValidation.checkSubmissionAttachment("solution.py", "application/octet-stream", 100, 10))
        assertNull(FileValidation.checkSubmissionAttachment("work.xlsx", "application/octet-stream", 100, 10))
        assertNull(FileValidation.checkSubmissionAttachment("table.ods", "application/octet-stream", 100, 10))
        assertEquals("Недопустимый формат файла: run.exe", FileValidation.checkSubmissionAttachment("run.exe", "application/octet-stream", 100, 10))
        assertEquals("Недопустимый формат файла: fake.png", FileValidation.checkSubmissionAttachment("fake.png", "text/plain", 100, 10))
    }

    @Test
    fun `solution video must match extension and media type`() {
        assertNull(FileValidation.checkSolutionVideo("analysis.mp4", "video/mp4", 100, 10))
        assertNull(FileValidation.checkSolutionVideo("analysis.webm", "video/webm", 100, 10))
        assertEquals("Недопустимый тип файла: video/webm", FileValidation.checkSolutionVideo("analysis.mp4", "video/webm", 100, 10))
    }

    private fun bytes(vararg values: Int) = ByteArrayInputStream(values.map(Int::toByte).toByteArray())
}
