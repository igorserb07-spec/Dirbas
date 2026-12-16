package io.github.Is.Dirbas

import android.content.Context
import android.content.SharedPreferences

/**
 * Обёртка над SharedPreferences: типизированные свойства вместо
 * `getBoolean(KEY, default)` в каждом месте UI.
 *
 * ## Обязательства вызывающего
 * `init()` - **до** первого чтения/записи любого свойства. Иначе
 * `lateinit prefs` кинет `UninitializedPropertyAccessException`.
 * Гарантируется вызовом в `MainActivity.onCreate` перед `setContent`.
 *
 * ## Почему `apply()`, а не `commit()`
 * `apply()` пишет на диск асинхронно и не блокирует UI. `commit()`
 * вернул бы Boolean об успехе, но для настроек это не нужно - сбой
 * записи prefs практически не случается, а блокировка main thread
 * заметна. Компромисс стандартный для Android.
 */
object AppSettings {
    private const val PREFS = "app_settings"
    private const val KEY_DARK_THEME = "dark_theme"
    private const val KEY_SELECTED_LIST_ID = "selected_list_id"

    /** Sentinel «ничего не выбрано». SharedPreferences не умеет `Int?`,
     *  поэтому null кодируется отрицательным id - реальные id начинаются с 1. */
    private const val NONE = -1
    private const val KEY_AUTO_ADVANCE = "auto_advance"
    private const val KEY_REVERSE_MODE = "reverse_mode"
    private const val KEY_AUDIO_DICTATION = "audio_dictation"

    var audioDictation: Boolean
        get() = prefs.getBoolean(KEY_AUDIO_DICTATION, false)
        set(value) = prefs.edit().putBoolean(KEY_AUDIO_DICTATION, value).apply()


    var autoAdvance: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ADVANCE, true)   // по умолчанию включено
        set(value) = prefs.edit().putBoolean(KEY_AUTO_ADVANCE, value).apply()

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        // applicationContext - чтобы не удерживать Activity в синглтоне
        // (иначе утечка при пересоздании).
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    var darkTheme: Boolean
        get() = prefs.getBoolean(KEY_DARK_THEME, false)
        set(value) = prefs.edit().putBoolean(KEY_DARK_THEME, value).apply()

    var selectedListId: Int?
        get() = prefs.getInt(KEY_SELECTED_LIST_ID, NONE).takeIf { it != NONE }
        set(value) {
            prefs.edit().apply {
                // null → remove: не оставляем в prefs «мёртвый» id удалённого
                // списка. Иначе после перезапуска снова был бы выбран
                // несуществующий список.
                if (value == null) remove(KEY_SELECTED_LIST_ID)
                else putInt(KEY_SELECTED_LIST_ID, value)
            }.apply()
        }
    /**
     * Режим реверса: false = EN -> RU, true = RU -> EN.
     * По умолчанию выключен (стандартный режим).
     */
    var reverseMode: Boolean
        get() = prefs.getBoolean(KEY_REVERSE_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_REVERSE_MODE, value).apply()
}