package io.github.Is.Dirbas

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal object DirbasBackups {
    private const val LIMIT = 32 * 1024 * 1024
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Job>(Channel.CONFLATED)
    private data class Job(val context: Context, val generation: String, val lists: List<StoredList>)

    var status by mutableStateOf<String?>(null)
        private set

    init {
        scope.launch {
            for (job in queue) {
                val prefs = preferences(job.context)
                if (prefs.getString("generation", null) != job.generation) continue
                val message = try {
                    writeAutomatic(job)
                    "Последняя автокопия: ${SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date())}"
                } catch (_: Exception) {
                    "Автокопию записать не удалось. Проверьте папку или сохраните файл вручную."
                }
                withContext(Dispatchers.Main) {
                    if (prefs.getString("generation", null) == job.generation) status = message
                }
            }
        }
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences("dirbas_backup_destination", Context.MODE_PRIVATE)

    fun enabled(context: Context) = preferences(context).contains("tree")

    fun configuredStatus(context: Context) = status ?: if (enabled(context)) {
        val time = preferences(context).getLong("last", 0L)
        if (time == 0L) "Автокопии ещё нет."
        else "Последняя автокопия: ${SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(time))}"
    } else "Автокопии выключены."

    fun configure(context: Context, uri: Uri, snapshot: List<StoredList>) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(uri, flags)
        val preferences = preferences(context)
        val previous = preferences.getString("tree", null)
        if (previous != uri.toString()) {
            preferences.edit().clear().putString("tree", uri.toString())
                .putString("generation", UUID.randomUUID().toString()).apply()
            previous?.let {
                runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(it), flags) }
            }
        }
        status = "Сохраняю автокопию…"
        enqueue(context, snapshot)
    }

    fun disable(context: Context) {
        val preferences = preferences(context)
        val tree = preferences.getString("tree", null)
        preferences.edit().clear().apply()
        if (tree != null) runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(tree),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        status = null // Documents remain in the user's folder.
    }

    fun enqueue(context: Context, snapshot: List<StoredList>) {
        val generation = preferences(context).getString("generation", null) ?: return
        queue.trySend(Job(context.applicationContext, generation, snapshot))
    }

    fun read(context: Context, uri: Uri): List<StoredList> =
        WordListCodec.decode(readBytes(context, uri).decodeToString(throwOnInvalidSequence = true)).lists

    fun write(context: Context, uri: Uri, snapshot: List<StoredList>) {
        val bytes = WordListCodec.encode(snapshot).toByteArray(Charsets.UTF_8)
        require(bytes.size <= LIMIT) { "Backup exceeds size limit" }
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
            ?: throw IOException("Cannot write backup")
        if (!bytes.contentEquals(readBytes(context, uri))) throw IOException("Backup verification failed")
    }

    private fun readBytes(context: Context, uri: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read backup")
        return input.use {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var count = it.read(buffer)
            while (count >= 0) {
                if (count > LIMIT - out.size()) throw IOException("Backup exceeds size limit")
                out.write(buffer, 0, count)
                count = it.read(buffer)
            }
            out.toByteArray()
        }
    }

    private fun writeAutomatic(job: Job) {
        val prefs = preferences(job.context)
        val rawTree = prefs.getString("tree", null) ?: throw IOException("No backup folder")
        // Only overwrite documents created by this setup. Keep the other, verified slot intact.
        val last = prefs.getInt("slot", -1)
        val slot = if (last == 0) 1 else 0
        fun active() = prefs.getString("generation", null) == job.generation
        if (!active()) return
        val tree = Uri.parse(rawTree)
        val resolver = job.context.contentResolver
        val key = "slotUri$slot"
        val previousUri = prefs.getString(key, null)?.let(Uri::parse)
        val fileName = "Dirbas-auto-${job.generation.take(8)}-${slot + 1}.json"
        fun makeDocument(): Uri = DocumentsContract.createDocument(
            resolver, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)),
            "application/json", fileName
        ) ?: throw IOException("Cannot create backup")
        val uri = if (previousUri != null) {
            try {
                write(job.context, previousUri, job.lists)
                previousUri
            } catch (_: java.io.FileNotFoundException) {
                if (!active()) return
                makeDocument().also { write(job.context, it, job.lists) }
            }
        } else makeDocument().also { write(job.context, it, job.lists) }
        if (active()) prefs.edit().putInt("slot", slot).putString(key, uri.toString())
            .putLong("last", System.currentTimeMillis()).commit()
    }
}
