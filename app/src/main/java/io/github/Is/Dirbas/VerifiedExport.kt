package io.github.Is.Dirbas

import java.io.InputStream
import java.io.OutputStream

/** A SAF provider may return null or silently truncate a document. */
internal fun writeVerified(
    bytes: ByteArray,
    openOutput: () -> OutputStream?,
    openInput: () -> InputStream?
): Boolean {
    openOutput()?.use { it.write(bytes) } ?: return false
    return openInput()?.use { input ->
        val buffer = ByteArray(8192)
        var offset = 0
        while (offset < bytes.size) {
            val n = input.read(buffer, 0, minOf(buffer.size, bytes.size - offset))
            if (n <= 0) return false
            for (i in 0 until n) if (buffer[i] != bytes[offset++]) return false
        }
        input.read() == -1
    } ?: false
}
