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

    /**
     * Wyświetlanie przy połączeniu: "sheet" (panel od dołu, domyślnie), "center" (okienko na środku),
     * "banner" (pasek u góry), "notification" (tylko powiadomienie), "off" (wyłączone).
     * Bez zapisanej wartości: wyłączona nakładka z wcześniejszych wersji → "off".
     */
    var callDisplay: String
        get() = sp.getString("call_display", null)?.takeIf { it in CALL_DISPLAYS } ?: if (overlayEnabled) "sheet" else "off"
        set(v) { sp.edit().putString("call_display", v).putBoolean("overlay_enabled", v != "off").apply() }

    /** Przy zablokowanym telefonie: "notification" (domyślnie), "fullscreen" (pełny ekran), "off". */
    var lockDisplay: String
        get() = sp.getString("lock_display", "notification")?.takeIf { it in listOf("notification", "fullscreen", "off") } ?: "notification"
        set(v) = sp.edit().putString("lock_display", v).apply()

    /** Wibracja przy oznaczaniu jako zrealizowane i przy „Cofnij”. */
    var haptics: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) = sp.edit().putBoolean("haptics", v).apply()

    /** Sposób oznaczania jako zrealizowane: "both" (domyślnie), "circle" (kółko), "swipe" (przesunięcie, bez kółka). */
    var doneMode: String
        get() = sp.getString("done_mode", "both")?.takeIf { it in listOf("both", "circle", "swipe") } ?: "both"
        set(v) = sp.edit().putString("done_mode", v).apply()

    /** Przewodnik pierwszego uruchomienia zakończony (lub pominięty). */
    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding_done", false)
        set(v) = sp.edit().putBoolean("onboarding_done", v).apply()

    /** Pokazuj także dla numerów bez zamówień i bez historii (nieznanych). */
    var showForUnknown: Boolean
        get() = sp.getBoolean("show_for_unknown", true)
        set(v) = sp.edit().putBoolean("show_for_unknown", v).apply()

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
    /** Ostatni przychodzący numer zaakceptowanej sesji; nie kasowany po zamknięciu panelu. */
    var lastIncomingNumber: String?
        get() = sp.getString("last_incoming_number", null)
        set(v) = sp.edit().putString("last_incoming_number", v).apply()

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
    /** Zamknij okno nakładki po zakończeniu rozmowy (domyślnie NIE – okno zostaje do zamknięcia/zapisu). */
    /** Karty SIM obsługiwane przez aplikację („subId:slot”); puste = wszystkie. */
    var simFilter: Set<String>
        get() = sp.getStringSet("simFilter", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("simFilter", v).apply()
    /** Gdy nie da się ustalić karty połączenia: true = pokaż (domyślnie), false = nie pokazuj (v1.45). */
    var simUnknownShow: Boolean
        get() = sp.getBoolean("simUnknownShow", false) // v1.51: domyślnie nie pokazuj (przy wybranej karcie)
        set(v) = sp.edit().putBoolean("simUnknownShow", v).apply()
    /** Diagnostyka: karta ostatniego połączenia przychodzącego (v1.45). */
    var lastSimDiag: String
        get() = sp.getString("lastSimDiag", "") ?: ""
        set(v) = sp.edit().putString("lastSimDiag", v).apply()
    // ---- dojazd (v1.23)
    var baseAddress: String
        get() = sp.getString("baseAddress", "") ?: ""
        set(v) = sp.edit().putString("baseAddress", v).apply()
    var baseLat: String
        get() = sp.getString("baseLat", "") ?: ""
        set(v) = sp.edit().putString("baseLat", v).apply()
    var baseLon: String
        get() = sp.getString("baseLon", "") ?: ""
        set(v) = sp.edit().putString("baseLon", v).apply()
    var distTiers: String
        get() = sp.getString("distTiers", null) ?: Dojazd.encodeTiers(Dojazd.DEFAULT_TIERS)
        set(v) = sp.edit().putString("distTiers", v).apply()
    var distTiersSmall: String
        get() = sp.getString("distTiersSmall", null) ?: distTiers
        set(v) = sp.edit().putString("distTiersSmall", v).apply()
    var distTiersLarge: String
        get() = sp.getString("distTiersLarge", null) ?: distTiers
        set(v) = sp.edit().putString("distTiersLarge", v).apply()
    fun distTiersFor(car: DeliveryCar): String = when (car) {
        DeliveryCar.SMALL -> distTiersSmall
        DeliveryCar.LARGE -> distTiersLarge
    }
    /** Domyślne auto do dostaw: "male" (do 5 mp) albo "duze" (do 10 mp). */
    var defaultVehicle: String
        get() = sp.getString("defaultVehicle", "male") ?: "male"
        set(v) = sp.edit().putString("defaultVehicle", v).apply()
    /** Ostrzegaj, gdy zamówienie ma więcej mp niż wybrane auto. */
    var vehicleWarn: Boolean
        get() = sp.getBoolean("vehicleWarn", true)
        set(v) = sp.edit().putBoolean("vehicleWarn", v).apply()
    /** "osm" (domyślnie) albo "google". */
    var distProvider: String
        get() = sp.getString("distProvider", "osm") ?: "osm"
        set(v) = sp.edit().putString("distProvider", v).apply()
    var googleKey: String
        get() = sp.getString("googleKey", "") ?: ""
        set(v) = sp.edit().putString("googleKey", v).apply()
    /** Położenie etykiet VIP i ceny: false = u góry (nad ilością drewna, domyślnie), true = na dole kafelka (obok daty). */
    /** Widok klasyczny listy (minimalne wiersze jak w Google Tasks, bez kolorów i etykiet). */
    var classicView: Boolean
        get() = sp.getBoolean("classic_view", false)
        set(v) = sp.edit().putBoolean("classic_view", v).apply()

    /** v1.78: wygląd widoku klasycznego – legacy / sage / navy / terracotta / graphite (domyślnie dotychczasowy). */
    var classicListStyle: String
        get() = sp.getString("classic_list_style", "legacy") ?: "legacy"
        set(v) = sp.edit().putString("classic_list_style", v).apply()

    var labelsBottom: Boolean
        get() = sp.getString("labels_pos", "top") == "bottom"
        set(v) = sp.edit().putString("labels_pos", if (v) "bottom" else "top").apply()
    /** v1.64: po oznaczeniu kafelka jako zrealizowany otwórz mapę z adresem (domyślnie wyłączone). */
    var mapAfterDone: Boolean
        get() = sp.getBoolean("mapAfterDone", false)
        set(v) = sp.edit().putBoolean("mapAfterDone", v).apply()
    var showKm: Boolean
        get() = sp.getBoolean("showKm", true)
        set(v) = sp.edit().putBoolean("showKm", v).apply()
    /** v1.57: pływająca ikonka (domyślnie wyłączona) i jej położenie. */
    /** v1.61: „Wyłącz aplikację” – nic nie działa w tle do ponownego otwarcia. */
    var paused: Boolean
        get() = sp.getBoolean("appPaused", false)
        set(v) { sp.edit().putBoolean("appPaused", v).commit() }
    /** v1.61: wydatki i korekty saszetki (zapis tekstowy). */
    var settlementExpenses: String
        get() = sp.getString("settlementExpenses", "") ?: ""
        set(v) = sp.edit().putString("settlementExpenses", v).apply()
    var bubbleOn: Boolean
        get() = sp.getBoolean("bubbleOn", false)
        set(v) = sp.edit().putBoolean("bubbleOn", v).apply()
    /** v1.58: opcje pływającej ikonki. */
    var bubbleBanner: Boolean
        get() = sp.getBoolean("bubbleBanner", true)
        set(v) = sp.edit().putBoolean("bubbleBanner", v).apply()
    var bubbleKeep: Boolean
        get() = sp.getBoolean("bubbleKeep", true)
        set(v) = sp.edit().putBoolean("bubbleKeep", v).apply()
    /** Automatyczne zamknięcie paska po N min (0 = wył.). */
    var bubbleAutoHideMin: Int
        get() = sp.getInt("bubbleAutoHideMin", 0)
        set(v) = sp.edit().putInt("bubbleAutoHideMin", v).apply()
    var bubbleWindowAfterAnswer: Boolean
        get() = sp.getBoolean("bubbleWindowAfterAnswer", false)
        set(v) = sp.edit().putBoolean("bubbleWindowAfterAnswer", v).apply()
    var bubbleWide: Boolean
        get() = sp.getBoolean("bubbleWide", false)
        set(v) = sp.edit().putBoolean("bubbleWide", v).apply()
    /** Krycie paska w % (100/90/80/70). */
    var bubbleAlpha: Int
        get() = sp.getInt("bubbleAlpha", 100)
        set(v) = sp.edit().putInt("bubbleAlpha", v).apply()
    /** Rozmiar ikonki w dp (40/52/64). */
    var bubbleSizeDp: Int
        get() = sp.getInt("bubbleSizeDp", 52)
        set(v) = sp.edit().putInt("bubbleSizeDp", v).apply()
    var bubbleRight: Boolean
        get() = sp.getBoolean("bubbleRight", true)
        set(v) = sp.edit().putBoolean("bubbleRight", v).apply()
    var bubbleY: Int
        get() = sp.getInt("bubbleY", -1)
        set(v) = sp.edit().putInt("bubbleY", v).apply()
    var closeOverlayAfterCall: Boolean
        get() = sp.getBoolean("closeOverlayAfterCall", false)
        set(v) = sp.edit().putBoolean("closeOverlayAfterCall", v).apply()
    /** Dzienny limit mp (planowanie dostaw), tekst; puste = 25. */
    /** Ostatnie rozliczenie (ms); 0 = jeszcze nie było. */
    var settlementSince: Long
        get() = sp.getLong("settlementSince", 0L)
        set(v) = sp.edit().putLong("settlementSince", v).apply()
    /** Numer telefonu szefa do SMS z rozliczeniem. */
    /** Numer sekretarki (WhatsApp) do „Wyślij fakturę”. */
    var secretaryNumber: String
        get() = sp.getString("secretaryNumber", "") ?: ""
        set(v) = sp.edit().putString("secretaryNumber", v).apply()
    var settlementNumber: String
        get() = sp.getString("settlementNumber", "") ?: ""
        set(v) = sp.edit().putString("settlementNumber", v).apply()
    /** Zapamiętana karta SIM do SMS (subscriptionId); -1 = pytaj. */
    var settlementSubId: Int
        get() = sp.getInt("settlementSubId", -1)
        set(v) = sp.edit().putInt("settlementSubId", v).apply()
    var settlementHistory: String
        get() = sp.getString("settlementHistory", "") ?: ""
        set(v) = sp.edit().putString("settlementHistory", v).apply()
    /** Przypomnienia o terminach samochodów: ile dni przed (domyślnie 30,14,7,1 i w dniu terminu). */
    var reminderLeads: String
        get() = sp.getString("reminderLeads", null) ?: Reminders.encodeLeads(Reminders.DEFAULT_LEADS)
        set(v) = sp.edit().putString("reminderLeads", v).apply()
    var dismissedReminders: Set<String>
        get() = sp.getStringSet("dismissedReminders", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("dismissedReminders", v).apply()
    var sentReminders: Set<String>
        get() = sp.getStringSet("sentReminders", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("sentReminders", v).apply()
    /** Uwzględniaj polskie święta jako dni wolne (kalendarze, wolny termin, ostrzeżenie przy zapisie). */
    var holidays: Boolean
        get() = sp.getBoolean("holidays", true)
        set(v) = sp.edit().putBoolean("holidays", v).apply()

    var dailyLimit: String
        get() = sp.getString("dailyLimit", "") ?: ""
        set(v) = sp.edit().putString("dailyLimit", v).apply()
    /** Dni pracy jako cyfry 1..6 (pn..sb); domyślnie pn–pt. Niedziela nigdy. */
    var workDays: String
        get() = sp.getString("workDays", "12345") ?: "12345"
        set(v) = sp.edit().putString("workDays", v).apply()
    /** Wyjątki od dni pracy: "yyyy-MM-dd=1|0". */
    var dayOverrides: Set<String>
        get() = sp.getStringSet("dayOverrides", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("dayOverrides", v).apply()
    var pricePallet: String
        get() = sp.getString("pricePallet", "") ?: ""
        set(v) = sp.edit().putString("pricePallet", v).apply()
    /** v1.69: cena za 1 paletę ze ścinkami (puste = brak automatycznej ceny). */
    var pricePalletScinki: String
        get() = sp.getString("pricePalletScinki", "") ?: ""
        set(v) = sp.edit().putString("pricePalletScinki", v).apply()
    var priceScinki: String
        get() = sp.getString("priceScinki", "") ?: ""
        set(v) = sp.edit().putString("priceScinki", v).apply()
    var price20: String
        get() = sp.getString("price20", "") ?: ""
        set(v) = sp.edit().putString("price20", v).apply()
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

    /** Kolor akcentu: "orange" (domyślnie), "blue", "teal", "amber" – patrz ui.AppPalettes.
     *  Wartości z v1.11 ("a1"…"a4") → pomarańcz. */
    var colorStyle: String
        get() = (sp.getString("color_style", "orange") ?: "orange").let { if (it in listOf("orange", "blue", "teal", "amber")) it else "orange" }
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
        val CALL_DISPLAYS = listOf("sheet", "center", "banner", "notification", "off")
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
    }
}
