package io.github.Is.Dirbas

import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class VerifiedExportTest {
    @Test fun nullStreamsAndSilentDataLossCannotReportSuccess() {
        val bytes = "слово".toByteArray()
        val output = ByteArrayOutputStream()
        assertFalse(writeVerified(bytes, { null }, { bytes.inputStream() }))
        assertFalse(writeVerified(bytes, { output }, { null }))
        for (invalid in listOf(bytes.dropLast(1).toByteArray(), bytes + 0, ByteArray(bytes.size))) {
            assertFalse(writeVerified(bytes, { output }, { invalid.inputStream() }))
        }
        output.reset()
        assertTrue(writeVerified(bytes, { output }, { output.toByteArray().inputStream() }))
    }
}
