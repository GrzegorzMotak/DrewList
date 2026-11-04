package pl.motak.zamowienia.data

/** v1.67: adres URI dla aplikacji SMS (czysta logika – testowana). Pusty numer = bez odbiorcy. */
object SmsUri {
    fun recipient(vararg candidates: String?): String =
        candidates.firstNotNullOfOrNull { c -> c?.trim()?.filter { it.isDigit() || it == '+' }?.takeIf { it.count(Char::isDigit) >= 3 } }.orEmpty()
    fun smstoPlain(number: String): String = "smsto:" + number
}
