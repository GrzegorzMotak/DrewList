package pl.motak.zamowienia.data

/**
 * Obliczenia położenia pływającej ikonki (czyste funkcje – testy jednostkowe).
 * Widoczny obszar to ekran minus wcięcia paska stanu, nawigacji i wycięcia (gesture / 3 przyciski).
 */
object BubbleGeom {
    /** Wcięcia systemowe: lewo / góra / prawo / dół w pikselach (nie współrzędne). */
    data class Insets(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0) {
        fun l() = left.coerceAtLeast(0)
        fun t() = top.coerceAtLeast(0)
        fun r() = right.coerceAtLeast(0)
        fun b() = bottom.coerceAtLeast(0)
    }

    /** Wartość w [0, screen - size]; przy rozmiarze większym niż ekran – 0. Odporne na NaN/ujemne. */
    fun clamp(v: Float, size: Int, screen: Int): Int = clampY(v, size, screen, Insets())
    fun clamp(v: Int, size: Int, screen: Int): Int = clamp(v.toFloat(), size, screen)

    fun visibleLeft(insets: Insets): Int = insets.l()
    fun visibleTop(insets: Insets): Int = insets.t()
    fun visibleRight(screenW: Int, insets: Insets): Int = maxOf(0, screenW - insets.r())
    fun visibleBottom(screenH: Int, insets: Insets): Int = maxOf(0, screenH - insets.b())

    /** X tak, by całe okno o szerokości [width] mieściło się między lewym a prawym wcięciem. */
    fun clampX(v: Float, width: Int, screenW: Int, insets: Insets = Insets()): Int {
        val lo = visibleLeft(insets)
        val hi = maxOf(lo, visibleRight(screenW, insets) - maxOf(0, width))
        if (v.isNaN()) return lo
        return v.coerceIn(lo.toFloat(), hi.toFloat()).toInt()
    }
    fun clampX(v: Int, width: Int, screenW: Int, insets: Insets = Insets()): Int =
        clampX(v.toFloat(), width, screenW, insets)

    /** Y tak, by całe okno o wysokości [height] mieściło się między paskiem stanu a nawigacją. */
    fun clampY(v: Float, height: Int, screenH: Int, insets: Insets = Insets()): Int {
        val lo = visibleTop(insets)
        val hi = maxOf(lo, visibleBottom(screenH, insets) - maxOf(0, height))
        if (v.isNaN()) return lo
        return v.coerceIn(lo.toFloat(), hi.toFloat()).toInt()
    }
    fun clampY(v: Int, height: Int, screenH: Int, insets: Insets = Insets()): Int =
        clampY(v.toFloat(), height, screenH, insets)

    data class Pos(val x: Int, val y: Int)

    fun clampPos(x: Float, y: Float, width: Int, height: Int, screenW: Int, screenH: Int, insets: Insets): Pos =
        Pos(clampX(x, width, screenW, insets), clampY(y, height, screenH, insets))

    fun clampPos(x: Int, y: Int, width: Int, height: Int, screenW: Int, screenH: Int, insets: Insets): Pos =
        clampPos(x.toFloat(), y.toFloat(), width, height, screenW, screenH, insets)

    /** Czy okno wystaje poza widoczny obszar (np. zapisana pozycja albo zmiana obrotu). */
    fun isOutOfBounds(x: Int, y: Int, width: Int, height: Int, screenW: Int, screenH: Int, insets: Insets): Boolean {
        val p = clampPos(x, y, width, height, screenW, screenH, insets)
        return p.x != x || p.y != y
    }

    /** Strona po upuszczeniu: wg środka ikonki względem środka ekranu. */
    fun isRight(touchX: Float, screenW: Int): Boolean = !touchX.isNaN() && touchX > screenW / 2f

    /** X okna przyklejonego do krawędzi (total = szerokość całego okna), w granicach wcięć. */
    fun snapX(right: Boolean, total: Int, screenW: Int, insets: Insets = Insets()): Int =
        if (right) clampX((screenW - maxOf(0, total)).toFloat(), total, screenW, insets)
        else clampX(0f, total, screenW, insets)


    /**
     * Y rozwiniętego paska: na wysokości ikonki, nie wyżej niż pod paskiem stanu
     * i nie przy dolnej części ekranu (przyciski Odbierz/Odrzuć + pasek nawigacji).
     */
    fun expandedY(iconY: Int, screenH: Int, top: Int, bottomReserve: Int): Int {
        val maxY = maxOf(top, (screenH * 0.62f).toInt() - bottomReserve)
        return iconY.coerceIn(top, maxOf(top, maxY))
    }

    fun expandedY(iconY: Int, screenH: Int, insets: Insets, extraBottomReserve: Int): Int =
        expandedY(iconY, screenH, insets.t(), insets.b() + extraBottomReserve.coerceAtLeast(0))
}
