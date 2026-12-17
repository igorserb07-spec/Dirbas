package io.github.Is.Dirbas

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SettingsMigrationTest {
    @Test fun migratesAllSettingsAndKeepsBackupFolderPreferencesSeparate() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val name = "settings_migration_$id"
        val backupName = "backup_config_$id"
        val legacy = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val backup = context.getSharedPreferences(backupName, Context.MODE_PRIVATE)
        assertTrue(legacy.edit().putBoolean("dark_theme", true).putInt("selected_list_id", 42)
            .putBoolean("auto_advance", false).putBoolean("reverse_mode", true)
            .putBoolean("audio_dictation", true).commit())
        assertTrue(backup.edit().putString("tree", "content://test/tree/mock").putString("generation", "seed").commit())
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val file = context.preferencesDataStoreFile(name)
        try {
            val store = PreferenceDataStoreFactory.create(
                migrations = listOf(legacySettingsMigration(context, name)),
                scope = scope,
                produceFile = { file }
            )
            val moved = store.data.first()
            assertEquals(Settings(true, 42, false, true, true), AppSettings.decode(moved))
            assertEquals("content://test/tree/mock", backup.getString("tree", null))
            assertEquals("seed", backup.getString("generation", null))
            assertFalse(legacy.contains("dark_theme"))
        } finally {
            scope.cancel()
            file.delete()
            legacy.edit().clear().commit()
            backup.edit().clear().commit()
        }
    }
}
