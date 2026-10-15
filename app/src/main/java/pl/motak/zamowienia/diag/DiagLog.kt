package pl.motak.zamowienia.diag

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.StrictMode
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineExceptionHandler
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Dziennik diagnostyczny w plikach aplikacji (bez internetu): awarie, błędy synchronizacji,
 * zawieszenia wątku UI (watchdog) i naruszenia StrictMode. "Wyślij log błędów" w Ustawieniach.
 */
object DiagLog {
    private const val TAG = "DiagLog"
    private const val MAX_BYTES = 256 * 1024
    @Volatile private var file: File? = null
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "diag-log").apply { isDaemon = true } }
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
    private val seen = HashSet<String>()

    /** Wspólny handler dla korutyn w tle – błąd nigdy nie zamyka aplikacji. */
    val handler = CoroutineExceptionHandler { _, e -> error("coroutine", "Nieobsłużony błąd w tle", e) }

    fun init(context: Context, versionName: String) {
        file = File(context.filesDir, "diag.log")
        info("app", "Start DrewList $versionName, Android ${Build.VERSION.RELEASE} (${Build.MANUFACTURER} ${Build.MODEL})")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // zapis synchroniczny – proces zaraz się kończy
            writeNow("CRASH", "crash", "Awaria w wątku ${t.name}", e)
            saveLastError(context, "Awaria w wątku ${t.name}", e)
            previous?.uncaughtException(t, e)
        }
        installStrictMode()
        startWatchdog()
    }

    /** v1.60: „Ostatni błąd” do podglądu w Ustawieniach. */
    fun saveLastError(context: Context, msg: String, e: Throwable) {
        runCatching {
            File(context.applicationContext.filesDir, "last_error.txt").writeText(
                fmt.format(java.util.Date()) + "  " + msg + "\n" + android.util.Log.getStackTraceString(e).take(4000))
        }
    }
    fun lastError(context: Context): String? = runCatching { File(context.filesDir, "last_error.txt").takeIf { it.exists() }?.readText()?.ifBlank { null } }.getOrNull()
    fun clearLastError(context: Context) { runCatching { File(context.filesDir, "last_error.txt").delete() } }

    fun info(tag: String, msg: String) = append("INFO", tag, msg, null)
    fun warn(tag: String, msg: String, e: Throwable? = null) = append("WARN", tag, msg, e)
    fun error(tag: String, msg: String, e: Throwable? = null) = append("ERROR", tag, msg, e)

    private fun append(level: String, tag: String, msg: String, e: Throwable?) {
        if (level != "INFO") Log.w(TAG, "$tag: $msg", e)
        val f = file ?: return
        writer.execute { writeTo(f, level, tag, msg, e) }
    }

    private fun writeNow(level: String, tag: String, msg: String, e: Throwable?) {
        val f = file ?: return
        runCatching { writeTo(f, level, tag, msg, e) }
    }

    @Synchronized private fun writeTo(f: File, level: String, tag: String, msg: String, e: Throwable?) {
        try {
            if (f.length() > MAX_BYTES) {
                val keep = f.readText().takeLast(MAX_BYTES / 2)
                f.writeText("…(ucięto starsze wpisy)\n$keep")
            }
            val line = buildString {
                append(fmt.format(Date())).append(' ').append(level).append(' ').append(tag).append(": ").append(msg).append('\n')
                if (e != null) append(Log.getStackTraceString(e).lineSequence().take(40).joinToString("\n")).append('\n')
            }
            f.appendText(line)
        } catch (_: Exception) { }
    }

    /** StrictMode: sieć na wątku UI, wolne wywołania, niezamknięte zasoby → do dziennika (bez zamykania aplikacji). */
    private fun installStrictMode() {
        val exec = Executors.newSingleThreadExecutor()
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectNetwork().detectCustomSlowCalls().detectResourceMismatches()
                .penaltyListener(exec) { v -> once("strict-" + v.javaClass.simpleName + (v.stackTrace.getOrNull(2)?.toString() ?: "")) { warn("strictmode", "Wątek UI: ${v.javaClass.simpleName}", v) } }
                .build()
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects().detectLeakedSqlLiteObjects()
                .penaltyListener(exec) { v -> once("vm-" + v.javaClass.simpleName) { warn("strictmode", "VM: ${v.javaClass.simpleName}", v) } }
                .build()
        )
    }

    private inline fun once(key: String, block: () -> Unit) {
        val first = synchronized(seen) { seen.size < 200 && seen.add(key) }
        if (first) block()
    }

    /** Watchdog: jeśli wątek UI nie odpowiada ≥ 4 s, zapisuje stos wątku UI (przyczyna zawieszenia). */
    private fun startWatchdog() {
        val main = Handler(Looper.getMainLooper())
        Thread({
            var reported = false
            while (true) {
                val ticked = java.util.concurrent.atomic.AtomicBoolean(false)
                val tick = Runnable { ticked.set(true) }
                main.post(tick)
                try { Thread.sleep(4_000) } catch (_: InterruptedException) { return@Thread }
                if (!ticked.get()) {
                    if (!reported) {
                        val st = Looper.getMainLooper().thread.stackTrace
                        error("watchdog", "Wątek UI zablokowany ≥ 4 s:\n" + st.take(30).joinToString("\n") { "    at $it" })
                        reported = true
                    }
                } else reported = false
                main.removeCallbacks(tick)
            }
        }, "ui-watchdog").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /** Intencja udostępnienia dziennika (np. e-mail, Messenger). */
    fun shareIntent(context: Context): Intent? {
        val f = file ?: return null
        if (!f.exists() || f.length() == 0L) return null
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val copy = File(dir, "DrewList_log.txt")
        f.copyTo(copy, overwrite = true)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", copy)
        return Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "DrewList – log błędów")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun size(): Long = file?.takeIf { it.exists() }?.length() ?: 0L

    fun clear() { file?.let { f -> writer.execute { runCatching { f.writeText("") } } } }
}
