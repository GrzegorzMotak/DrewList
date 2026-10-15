package pl.motak.zamowienia.data

/** v1.60: obliczenia położenia pływającej ikonki (czyste funkcje – testy jednostkowe). */
object BubbleGeom {
    /** Wartość w [0, screen - size]; przy rozmiarze większym niż ekran – 0. Odporne na NaN/ujemne. */
    fun clamp(v: Float, size: Int, screen: Int): Int {
        val max = maxOf(0, screen - maxOf(0, size))
        if (v.isNaN()) return 0
        return v.coerceIn(0f, max.toFloat()).toInt()
    }
    fun clamp(v: Int, size: Int, screen: Int): Int = clamp(v.toFloat(), size, screen)

    /** Strona po upuszczeniu: wg środka ikonki względem środka ekranu. */
    fun isRight(touchX: Float, screenW: Int): Boolean = !touchX.isNaN() && touchX > screenW / 2f

    /** X okna przyklejonego do krawędzi (total = szerokość całego okna). */
    fun snapX(right: Boolean, total: Int, screenW: Int): Int = if (right) maxOf(0, screenW - maxOf(0, total)) else 0

    /** Y rozwiniętego paska: na wysokości ikonki, nie wyżej niż pod paskiem stanu i nie przy dolnej części ekranu. */
    fun expandedY(iconY: Int, screenH: Int, top: Int, bottomReserve: Int): Int {
        val maxY = maxOf(top, (screenH * 0.62f).toInt() - bottomReserve)
        return iconY.coerceIn(top, maxY)
    }
}
