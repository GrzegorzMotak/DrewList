package pl.motak.zamowienia.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.motak.zamowienia.data.AppDatabase
import pl.motak.zamowienia.data.Delivery
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.data.isCancelled
import java.io.File
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Formaty kopii: CSV (Excel, polski: średnik, przecinek dziesiętny, UTF-8 z BOM) i pełna kopia JSON. */
object BackupFormat {
    const val FORMAT = 1
    private val num = DecimalFormat("0.##", DecimalFormatSymbols(Locale.forLanguageTag("pl-PL")))
    private val money = DecimalFormat("0.00", DecimalFormatSymbols(Locale.forLanguageTag("pl-PL")))

    private fun cell(v: String?): String {
        val s = v.orEmpty()
        return if (s.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    private fun csv(header: List<String>, rows: List<List<String?>>): String =
        "\uFEFF" + (listOf(header) + rows).joinToString("\r\n") { r -> r.joinToString(";") { cell(it) } } + "\r\n"

    fun deliveriesCsv(list: List<Delivery>): String = csv(
        listOf("Data realizacji", "Zamówienie", "Ilość (mp)", "Długość", "Cena za mp (zł)", "Kwota (zł)", "Telefon", "Adres"),
        list.sortedBy { it.completedDate }.map { d ->
            listOf(d.completedDate, d.title, num.format(d.mp), d.length, d.pricePerMp?.let { money.format(it) }, money.format(d.amount),
                d.phones.trim(',').split(',').filter { it.isNotBlank() }.joinToString(", ") { PhoneUtils.short(it) }, d.address)
        }
    )

    fun ordersCsv(list: List<Order>, listNames: Map<String, String>): String = csv(
        listOf("Lista", "Zamówienie", "Status", "Termin", "Telefon", "Adres", "Uwagi", "Dodano", "Zrealizowano", "Gwiazdka"),
        list.filter { !it.deleted }.map { o ->
            listOf(
                listNames[o.listId] ?: o.listId, o.title,
                when { o.isCancelled -> "Rezygnacja"; o.isCompleted -> "Zrealizowane"; else -> "Do realizacji" },
                o.due?.take(10),
                o.phones.trim(',').split(',').filter { it.isNotBlank() }.joinToString(", ") { PhoneUtils.short(it) },
                NotesFields.address(o.notes),
                NotesFields.fullText(o.notes),
                NotesFields.created(o.notes)?.let { NotesFields.formatStamp(it) },
                NotesFields.completed(o.notes)?.let { NotesFields.formatStamp(it) },
                if (o.starred) "tak" else "",
            )
        }
    )

    fun toJson(orders: List<Order>, deliveries: List<Delivery>, now: Long = System.currentTimeMillis(), vehicles: List<pl.motak.zamowienia.data.Vehicle> = emptyList(), blacklist: List<pl.motak.zamowienia.data.BlacklistEntry> = emptyList()): String {
        val root = JSONObject()
        root.put("app", "DrewList"); root.put("format", FORMAT); root.put("created", now)
        root.put("deliveries", JSONArray().apply {
            deliveries.forEach { d ->
                put(JSONObject().apply {
                    put("orderLocalId", d.orderLocalId); put("remoteId", d.remoteId ?: JSONObject.NULL)
                    put("title", d.title); put("mp", d.mp); put("length", d.length)
                    put("pricePerMp", d.pricePerMp ?: JSONObject.NULL); put("amount", d.amount)
                    put("completedDate", d.completedDate); put("createdAt", d.createdAt)
                    put("phones", d.phones); put("address", d.address ?: JSONObject.NULL)
                })
            }
        })
        root.put("blacklist", pl.motak.zamowienia.data.Blacklist.toJson(blacklist))
        root.put("vehicles", JSONArray().apply {
            vehicles.forEach { v ->
                put(JSONObject().apply {
                    put("name", v.name); put("plate", v.plate); put("inspection", v.inspection ?: JSONObject.NULL)
                    put("tacho", v.tacho ?: JSONObject.NULL); put("oc", v.oc ?: JSONObject.NULL); put("notes", v.notes)
                })
            }
        })
        root.put("orders", JSONArray().apply {
            orders.filter { !it.deleted }.forEach { o ->
                put(JSONObject().apply {
                    put("localId", o.localId); put("remoteId", o.remoteId ?: JSONObject.NULL); put("listId", o.listId)
                    put("title", o.title); put("notes", o.notes); put("due", o.due ?: JSONObject.NULL); put("status", o.status)
                    put("completedAt", o.completedAt ?: JSONObject.NULL); put("createdAt", o.createdAt ?: JSONObject.NULL)
                    put("starred", o.starred); put("phones", o.phones)
                })
            }
        })
        return root.toString(1)
    }

    private fun JSONObject.str(k: String): String? = if (isNull(k) || !has(k)) null else getString(k)

    fun deliveriesFromJson(json: String): List<Delivery> {
        val root = JSONObject(json)
        require(root.optString("app") == "DrewList") { "To nie jest kopia DrewList" }
        val arr = root.optJSONArray("deliveries") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val j = arr.getJSONObject(i)
            Delivery(
                orderLocalId = j.optLong("orderLocalId"), remoteId = j.str("remoteId"), title = j.optString("title"),
                mp = j.optDouble("mp", 0.0), length = j.optString("length"),
                pricePerMp = if (j.isNull("pricePerMp")) null else j.optDouble("pricePerMp"),
                amount = j.optDouble("amount", 0.0), completedDate = j.getString("completedDate"),
                createdAt = j.optLong("createdAt", System.currentTimeMillis()),
                phones = j.optString("phones"), address = j.str("address"),
            )
        }
    }

    fun vehiclesFromJson(json: String): List<pl.motak.zamowienia.data.Vehicle> {
        val arr = JSONObject(json).optJSONArray("vehicles") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val j = arr.getJSONObject(i)
            pl.motak.zamowienia.data.Vehicle(name = j.optString("name"), plate = j.optString("plate"), inspection = j.str("inspection"),
                tacho = j.str("tacho"), oc = j.str("oc"), notes = j.optString("notes"))
        }
    }

    /** Samochody z kopii, których nie ma w bazie (klucz: nazwa + rejestracja). */
    fun missingVehicles(existing: List<pl.motak.zamowienia.data.Vehicle>, imported: List<pl.motak.zamowienia.data.Vehicle>): List<pl.motak.zamowienia.data.Vehicle> {
        val keys = existing.map { it.name.trim().lowercase() + "|" + it.plate.trim().lowercase() }.toMutableSet()
        return imported.filter { keys.add(it.name.trim().lowercase() + "|" + it.plate.trim().lowercase()) }
    }

    /** Klucz deduplikacji: id zamówienia (Google, inaczej lokalne) + data realizacji. */
    fun key(d: Delivery): String = (d.remoteId?.let { "r:$it" } ?: "l:${d.orderLocalId}") + "|" + d.completedDate

    /** Wpisy z kopii, których nie ma w bazie. */
    fun missing(existing: List<Delivery>, imported: List<Delivery>): List<Delivery> {
        val keys = existing.map { key(it) }.toMutableSet()
        return imported.filter { keys.add(key(it)) }
    }
}

class BackupManager(private val context: Context) {
    private val db = AppDatabase.get(context)
    private val prefs = Prefs(context)

    suspend fun deliveriesCsv() = withContext(Dispatchers.IO) { BackupFormat.deliveriesCsv(db.deliveries().all()) }
    suspend fun ordersCsv() = withContext(Dispatchers.IO) { BackupFormat.ordersCsv(db.orders().all(), prefs.listNames) }
    suspend fun json() = withContext(Dispatchers.IO) { BackupFormat.toJson(db.orders().all(), db.deliveries().all(), vehicles = db.vehicles().all(), blacklist = pl.motak.zamowienia.data.Blacklist.all(context)) }

    suspend fun write(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /** Import pełnej kopii: przywraca statystyki (bez duplikatów). Zwraca liczbę dodanych wpisów. */
    suspend fun importJson(uri: Uri): Int = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }.removePrefix("\uFEFF")
        val imported = BackupFormat.deliveriesFromJson(text)
        val toAdd = BackupFormat.missing(db.deliveries().all(), imported)
        toAdd.forEach { db.deliveries().insert(it.copy(id = 0)) }
        val vAdd = BackupFormat.missingVehicles(db.vehicles().all(), BackupFormat.vehiclesFromJson(text))
        vAdd.forEach { db.vehicles().insert(it.copy(id = 0)) }
        if (vAdd.isNotEmpty()) pl.motak.zamowienia.call.ReminderScheduler.run(context)
        val bAdd = pl.motak.zamowienia.data.Blacklist.restore(context, pl.motak.zamowienia.data.Blacklist.fromJson(JSONObject(text).optJSONArray("blacklist")))
        toAdd.size + vAdd.size + bAdd
    }

    /** Udostępnianie (np. Gmail, Dysk): plik w cache + FileProvider. */
    suspend fun shareIntent(): Intent = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, fileName()).apply { writeText(BackupFormat.toJson(db.orders().all(), db.deliveries().all(), vehicles = db.vehicles().all(), blacklist = pl.motak.zamowienia.data.Blacklist.all(context))) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "DrewList – kopia danych ${LocalDate.now()}")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Kopia do wybranego folderu (automatyczna co tydzień albo "Zrób kopię teraz"). */
    suspend fun backupToFolder(): Boolean = withContext(Dispatchers.IO) {
        val tree = prefs.backupFolder?.let { Uri.parse(it) } ?: return@withContext false
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val doc = DocumentsContract.createDocument(context.contentResolver, parent, "application/json", fileName())
            ?: return@withContext false
        write(doc, BackupFormat.toJson(db.orders().all(), db.deliveries().all(), vehicles = db.vehicles().all(), blacklist = pl.motak.zamowienia.data.Blacklist.all(context)))
        prefs.lastBackup = System.currentTimeMillis()
        true
    }

    companion object {
        fun fileName(prefix: String = "DrewList_kopia", ext: String = "json") = "${prefix}_${LocalDate.now()}.$ext"
    }
}

/** Automatyczna kopia co tydzień do folderu wybranego przez użytkownika (SAF). */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if (Prefs(applicationContext).backupFolder != null && !Prefs(applicationContext).paused) BackupManager(applicationContext).backupToFolder()
        Result.success()
    } catch (e: Exception) {
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    companion object {
        private const val NAME = "backup_weekly"
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            if (Prefs(context).backupFolder == null) { wm.cancelUniqueWork(NAME); return }
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BackupWorker>(7, TimeUnit.DAYS).build())
        }
    }
}
