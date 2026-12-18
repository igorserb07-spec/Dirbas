package io.github.Is.Dirbas.progress

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.graphics.createBitmap
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import io.github.Is.Dirbas.R
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun shareProgressImage(context: Context, lines: List<String>) {
    val uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "progress-share")
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("Share directory unavailable")
        dir.listFiles()?.filter { it.isFile && it.name.startsWith("dirbas-") &&
            System.currentTimeMillis() - it.lastModified() > 86_400_000 }?.forEach { it.delete() }
        val bitmap = createBitmap(1080, 620)
        val file = File.createTempFile("dirbas-", ".png", dir)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 620f, 1080f, 0f, Color.rgb(9, 23, 58), Color.rgb(31, 78, 140), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, 1080f, 620f, paint)
            paint.shader = null
            lines.forEachIndexed { index, text ->
                paint.color = when (index) {
                    0 -> Color.rgb(255, 215, 136)
                    1 -> Color.rgb(200, 220, 247)
                    else -> Color.WHITE
                }
                paint.typeface = if (index == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                paint.textSize = if (index == 0) 72f else 44f
                val width = paint.measureText(text)
                if (width > 920f) paint.textSize *= 920f / width
                val y = if (index <= 1) 137f + index * 75f else 321f + (index - 2) * 83f
                canvas.drawText(text, 80f, y, paint)
            }
            file.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG write failed") }
            FileProvider.getUriForFile(context, context.packageName + ".progress-share", file)
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            bitmap.recycle()
        }
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("Dirbas", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.progress_share)))
}

internal fun shareDiagnostics(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.progress_share_diag)))
}
