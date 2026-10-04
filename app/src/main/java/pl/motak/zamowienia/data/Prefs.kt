package pl.motak.zamowienia.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var accountEmail: String?
        get() = sp.getString("account_email", null)
        set(v) = sp.edit().putString("account_email", v).apply()

    var signedIn: Boolean
        get() = sp.getBoolean("signed_in", false)
        set(v) = sp.edit().putBoolean("signed_in", v).apply()

    /** Wybrane listy zadań do synchronizacji (id list Google Tasks). */
    var selectedLists: Set<String>
        get() = sp.getStringSet("selected_lists", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("selected_lists", v).apply()

    /** Lista, do której trafiają nowe zamówienia. */
    var defaultList: String?
        get() = sp.getString("default_list", null)
        set(v) = sp.edit().putString("default_list", v).apply()

    /** Nazwy list (id -> nazwa) zapamiętane do wyświetlania offline. */
    var listNames: Map<String, String>
        get() = sp.getStringSet("list_names", emptySet())!!.mapNotNull {
            val i = it.indexOf('\u0001'); if (i < 0) null else it.substring(0, i) to it.substring(i + 1)
        }.toMap()
        set(v) = sp.edit().putStringSet("list_names", v.map { "${it.key}\u0001${it.value}" }.toSet()).apply()

    var showAfterCall: Boolean
        get() = sp.getBoolean("show_after_call", true)
        set(v) = sp.edit().putBoolean("show_after_call", v).apply()

    var overlayEnabled: Boolean
        get() = sp.getBoolean("overlay_enabled", true)
        set(v) = sp.edit().putBoolean("overlay_enabled", v).apply()

    var syncIntervalMinutes: Int
        get() = sp.getInt("sync_interval", 15) // 15 = "Adaptacyjnie" (domyślnie)
        set(v) = sp.edit().putInt("sync_interval", v).apply()

    /** v1.6: tryby "Adaptacyjnie" (15) i "Co 1 min" (1) – stare 30 min / 1 h / 3 h → Adaptacyjnie. Zwraca true, gdy zmieniono. */
    fun migrateSyncModeV16(): Boolean {
        if (sp.getBoolean("mig_sync_v16", false)) return false
        val changed = syncIntervalMinutes != 1 && syncIntervalMinutes != 15
        if (changed) syncIntervalMinutes = 15
        sp.edit().putBoolean("mig_sync_v16", true).apply()
        return changed
    }

    fun getFlag(key: String): Boolean = sp.getBoolean(key, false)
    fun setFlag(key: String) = sp.edit().putBoolean(key, true).apply()

    var clientDataBackfilled: Boolean
        get() = sp.getBoolean("client_backfill_v18", false)
        set(v) = sp.edit().putBoolean("client_backfill_v18", v).apply()

    /** Kopia danych: folder (SAF tree URI) dla automatycznej kopii tygodniowej; null = wyłączona. */
    var backupFolder: String?
        get() = sp.getString("backup_folder", null)
        set(v) = sp.edit().putString("backup_folder", v).apply()

    var lastBackup: Long
        get() = sp.getLong("last_backup", 0)
        set(v) = sp.edit().putLong("last_backup", v).apply()

    var lastSync: Long
        get() = sp.getLong("last_sync", 0)
        set(v) = sp.edit().putLong("last_sync", v).apply()

    var lastSyncError: String?
        get() = sp.getString("last_sync_error", null)
        set(v) = sp.edit().putString("last_sync_error", v).apply()

    /** Ostatni numer dzwoniący (dla ekranu "po rozmowie"). */
    var lastCallNumber: String?
        get() = sp.getString("last_call_number", null)
        set(v) = sp.edit().putString("last_call_number", v).apply()

    var lastCallShownAt: Long
        get() = sp.getLong("last_call_shown_at", 0)
        set(v) = sp.edit().putLong("last_call_shown_at", v).apply()

    /** Ceny za 1 mp w zł (tekst, np. "250" lub "250,50"); puste = brak. */
    var price: String
        get() = sp.getString("price", "") ?: ""
        set(v) = sp.edit().putString("price", v).apply()
    var price25: String
        get() = sp.getString("price25", "") ?: ""
        set(v) = sp.edit().putString("price25", v).apply()
    var price33: String
        get() = sp.getString("price33", "") ?: ""
        set(v) = sp.edit().putString("price33", v).apply()

    /** Wielkość kafelków: "compact" / "normal" (domyślnie) / "large". */
    var tileSize: String
        get() = sp.getString("tile_size", "normal") ?: "normal"
        set(v) = sp.edit().putString("tile_size", v).apply()

    /** Ostatnio oglądana lista na ekranie głównym. */
    var lastList: String?
        get() = sp.getString("last_list", null)
        set(v) = sp.edit().putString("last_list", v).apply()

    /** Motyw: "system" (domyślnie), "light", "dark". */
    var theme: String
        get() = sp.getString("theme", THEME_SYSTEM) ?: THEME_SYSTEM
        set(v) = sp.edit().putString("theme", v).apply()

    /** Kolor (styl) aplikacji: "a1" (domyślnie) … "a4" – patrz ui.AppPalettes. */
    var colorStyle: String
        get() = sp.getString("color_style", "a1") ?: "a1"
        set(v) = sp.edit().putString("color_style", v).apply()

    /** Czy użyć ciemnego motywu (dla nakładki – poza Compose). */
    fun isDark(systemDark: Boolean): Boolean = when (theme) {
        THEME_LIGHT -> false
        THEME_DARK -> true
        else -> systemDark
    }

    fun changes(): Flow<Unit> = callbackFlow {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        sp.registerOnSharedPreferenceChangeListener(l)
        trySend(Unit)
        awaitClose { sp.unregisterOnSharedPreferenceChangeListener(l) }
    }

    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
    }
}
