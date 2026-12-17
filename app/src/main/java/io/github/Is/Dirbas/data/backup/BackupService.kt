package io.github.Is.Dirbas.data.backup

import io.github.Is.Dirbas.*
import io.github.Is.Dirbas.R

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

import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal class BackupService {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Job>(Channel.CONFLATED)
    private data class Job(val context: Context, val generation: String, val lists: suspend () -> List<StoredList>)

    var status by mutableStateOf<String?>(null)
        private set

    init {
        scope.launch {
            for (job in queue) {
                val prefs = preferences(job.context)
                if (prefs.getString("generation", null) != job.generation) continue
                val message = try {
                    writeAutomatic(job)
                    job.context.getString(R.string.backup_auto_latest, SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date()))
                } catch (_: BackupSizeException) {
                    job.context.getString(R.string.backup_auto_large)
                } catch (_: Exception) {
                    job.context.getString(R.string.backup_auto_failed)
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
        if (time == 0L) context.getString(R.string.backup_auto_none)
        else context.getString(R.string.backup_auto_latest, SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(time)))
    } else context.getString(R.string.backup_auto_off)

    suspend fun configure(context: Context, uri: Uri, snapshot: suspend () -> List<StoredList>) {
        withContext(Dispatchers.IO) {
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
            withContext(Dispatchers.Main) { status = context.getString(R.string.backup_auto_saving) }
            enqueueJob(context, snapshot)
        }
    }

    suspend fun disable(context: Context) {
        withContext(Dispatchers.IO) {
            val preferences = preferences(context)
            val tree = preferences.getString("tree", null)
            preferences.edit().clear().apply()
            if (tree != null) runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(tree),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        withContext(Dispatchers.Main) { status = null } // Documents remain in the user's folder.
    }

    fun enqueue(context: Context, snapshot: List<StoredList>) = enqueueJob(context) { snapshot }

    private fun enqueueJob(context: Context, snapshot: suspend () -> List<StoredList>) {
        val generation = preferences(context).getString("generation", null) ?: return
        queue.trySend(Job(context.applicationContext, generation, snapshot))
    }

    fun read(context: Context, uri: Uri): BackupInspection =
        readFullBackup(context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read backup"))

    fun write(context: Context, uri: Uri, snapshot: List<StoredList>) {
        val resolver = context.contentResolver
        writeFullBackup(snapshot, { resolver.openOutputStream(uri, "wt") }, { resolver.openInputStream(uri) })
    }

    private suspend fun writeAutomatic(job: Job) {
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
        val lists = job.lists()
        if (!active()) return
        val uri = if (previousUri != null) {
            try {
                write(job.context, previousUri, lists)
                previousUri
            } catch (_: java.io.FileNotFoundException) {
                if (!active()) return
                makeDocument().also { write(job.context, it, lists) }
            }
        } else makeDocument().also { write(job.context, it, lists) }
        if (active()) prefs.edit().putInt("slot", slot).putString(key, uri.toString())
            .putLong("last", System.currentTimeMillis()).commit()
    }
}

internal val backupService = BackupService()
