package pl.motak.zamowienia.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Wpis ostrzeżenia (dawniej czarna lista; nazwy przechowywania bez zmian): numer (9 cyfr), powód, kiedy dodano. */
data class BlacklistEntry(val number: String, val reason: String, val addedAt: Long)

/**
 * Czarna lista numerów (lokalnie, SharedPreferences "blacklist": numer → JSON {reason, at}).
 * Niezależna od zamówień – działa też dla dzwoniącego bez zamówienia. Klucz: znormalizowany numer (9 cyfr).
 */
object Blacklist {
    /** Zmienia się po każdej modyfikacji – do odświeżania UI. */
    val version = MutableStateFlow(0)

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("blacklist", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<BlacklistEntry> = sp(ctx).all.mapNotNull { (k, v) ->
        val s = v as? String ?: return@mapNotNull null
        runCatching { val j = JSONObject(s); BlacklistEntry(k, j.optString("reason"), j.optLong("at")) }.getOrNull()
    }.sortedByDescending { it.addedAt }

    fun get(ctx: Context, rawNumber: String?): BlacklistEntry? {
        val n = PhoneUtils.normalize(rawNumber) ?: return null
        val s = sp(ctx).getString(n, null) ?: return null
        return runCatching { val j = JSONObject(s); BlacklistEntry(n, j.optString("reason"), j.optLong("at")) }.getOrNull()
    }

    /** Pierwszy numer z listy numerów (np. kolumny `phones` lub pola Telefon) będący na czarnej liście. */
    fun forNumbers(ctx: Context, numbers: List<String>): BlacklistEntry? = numbers.firstNotNullOfOrNull { get(ctx, it) }

    fun forPhonesColumn(ctx: Context, col: String?): BlacklistEntry? = forNumbers(ctx, PhoneUtils.fromColumn(col))

    fun isListed(ctx: Context, rawNumber: String?) = get(ctx, rawNumber) != null

    /** Dodaje lub zmienia powód (zachowuje datę dodania przy edycji). */
    fun put(ctx: Context, rawNumber: String?, reason: String) {
        val n = PhoneUtils.normalize(rawNumber) ?: return
        putLocal(ctx, n, reason)
        WarningNotes.propagate(ctx, n, reason.trim())
    }

    /** Tylko lokalnie (bez zapisu do notatek zadań) – np. import ostrzeżenia z notatek po synchronizacji. */
    fun putLocal(ctx: Context, n: String, reason: String) {
        val at = get(ctx, n)?.addedAt ?: System.currentTimeMillis()
        sp(ctx).edit().putString(n, encode(reason.trim(), at)).apply()
        version.value++
    }

    fun remove(ctx: Context, rawNumber: String?) {
        val n = PhoneUtils.normalize(rawNumber) ?: return
        sp(ctx).edit().remove(n).apply()
        version.value++
        WarningNotes.propagate(ctx, n, null)
    }

    /** Tylko lokalnie (bez zmian w notatkach zadań) – zapis z formularza zamówienia robi to sam po zapisie zamówienia. */
    fun removeLocal(ctx: Context, rawNumber: String?) {
        val n = PhoneUtils.normalize(rawNumber) ?: return
        if (sp(ctx).contains(n)) { sp(ctx).edit().remove(n).apply(); version.value++ }
    }

    internal fun encode(reason: String, at: Long) = JSONObject().put("reason", reason).put("at", at).toString()

    // ---- kopia JSON
    fun toJson(list: List<BlacklistEntry>): JSONArray = JSONArray().apply {
        list.forEach { put(JSONObject().put("number", it.number).put("reason", it.reason).put("addedAt", it.addedAt)) }
    }

    fun fromJson(arr: JSONArray?): List<BlacklistEntry> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val j = arr.optJSONObject(i) ?: return@mapNotNull null
            val n = PhoneUtils.normalize(j.optString("number")) ?: return@mapNotNull null
            BlacklistEntry(n, j.optString("reason"), j.optLong("addedAt"))
        }
    }

    /** Przywracanie: dodaje wpisy, których nie ma (istniejące zostają bez zmian). Zwraca liczbę dodanych. */
    fun restore(ctx: Context, list: List<BlacklistEntry>): Int {
        var added = 0
        val ed = sp(ctx).edit()
        list.forEach { if (get(ctx, it.number) == null) { ed.putString(it.number, encode(it.reason, it.addedAt)); added++ } }
        ed.apply(); if (added > 0) version.value++
        return added
    }

    /** Czysta logika dopasowania: pierwszy z numerów (dowolny format) obecny na liście. */
    fun match(list: List<BlacklistEntry>, numbers: List<String>): BlacklistEntry? {
        val keys = numbers.mapNotNull { PhoneUtils.normalize(it) }
        return keys.firstNotNullOfOrNull { k -> list.firstOrNull { it.number == k } }
    }

    /** Tekst etykiety / powiadomień: „⚠ powód” (sam tekst ostrzeżenia). */
    fun label(e: BlacklistEntry): String = "⚠ " + e.reason.replace('\n', ' ').trim().ifBlank { "(bez opisu)" }
}
