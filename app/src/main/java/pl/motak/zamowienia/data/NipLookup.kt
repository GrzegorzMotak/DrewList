package pl.motak.zamowienia.data

import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/** Biała lista podatników VAT (MF): nazwa firmy i adres po NIP. Bez klucza API. */
object NipLookup {
    data class Company(val name: String, val address: String?)
    sealed class Result {
        data class Found(val company: Company) : Result()
        object NotFound : Result()
        data class Error(val message: String) : Result()
    }

    fun url(nip: String, date: LocalDate = LocalDate.now()): String =
        "https://wl-api.mf.gov.pl/api/search/nip/${Nip.digits(nip)}?date=$date"

    /** Zapytanie sieciowe – wywoływać poza wątkiem głównym. */
    fun fetch(nip: String): Result {
        if (!Nip.isValid(nip)) return Result.Error("Niepoprawny NIP")
        return try {
            val c = (URL(url(nip)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 8000; setRequestProperty("Accept", "application/json")
            }
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            c.disconnect()
            if (code !in 200..299) {
                val msg = str(body, "message")
                if (code == 400 || code == 404) Result.NotFound else Result.Error(msg ?: "Błąd serwera ($code)")
            } else parse(body)
        } catch (e: Exception) {
            Result.Error("Brak połączenia z wykazem MF")
        }
    }

    /** Odpowiedź JSON → wynik (prosty parser, bez zależności). */
    fun parse(json: String): Result {
        val subjIdx = json.indexOf("\"subject\"")
        if (subjIdx < 0) return Result.NotFound
        val after = json.substring(subjIdx + 9).trimStart().removePrefix(":").trimStart()
        if (after.startsWith("null")) return Result.NotFound
        val name = str(after, "name")?.trim()?.takeIf { it.isNotEmpty() } ?: return Result.NotFound
        val addr = (str(after, "workingAddress") ?: str(after, "residenceAddress"))?.trim()?.takeIf { it.isNotEmpty() }
        return Result.Found(Company(name, addr))
    }

    private fun str(json: String, key: String): String? {
        val m = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*(null|\"((?:\\\\.|[^\"\\\\])*)\")").find(json) ?: return null
        if (m.groupValues[1] == "null") return null
        return unescape(m.groupValues[2])
    }

    private fun unescape(s: String): String {
        val sb = StringBuilder(); var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'u' -> if (i + 5 < s.length) { sb.append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 6; continue } else sb.append(n)
                    'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> {}
                    else -> sb.append(n)
                }
                i += 2
            } else { sb.append(ch); i++ }
        }
        return sb.toString()
    }
}
