package ru.infoschool.storage

import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileValidationTest {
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

    private fun bytes(vararg values: Int) = ByteArrayInputStream(values.map(Int::toByte).toByteArray())
}
