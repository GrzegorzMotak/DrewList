package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.BubbleGeom

class BubbleGeomTest {
    @Test fun clampInside() {
        assertEquals(100, BubbleGeom.clamp(100f, 150, 1080))
        assertEquals(0, BubbleGeom.clamp(-50f, 150, 1080))
        assertEquals(930, BubbleGeom.clamp(5000f, 150, 1080))
    }
    @Test fun clampWeird() {
        assertEquals(0, BubbleGeom.clamp(Float.NaN, 150, 1080))
        assertEquals(0, BubbleGeom.clamp(300f, 2000, 1080)) // okno szersze niż ekran
        assertEquals(0, BubbleGeom.clamp(10f, 150, 0))
        assertEquals(1080, BubbleGeom.clamp(Float.POSITIVE_INFINITY, 0, 1080))
    }
    @Test fun snap() {
        assertTrue(BubbleGeom.isRight(700f, 1080)); assertFalse(BubbleGeom.isRight(300f, 1080)); assertFalse(BubbleGeom.isRight(Float.NaN, 1080))
        assertEquals(930, BubbleGeom.snapX(true, 150, 1080)); assertEquals(0, BubbleGeom.snapX(false, 150, 1080))
        assertEquals(0, BubbleGeom.snapX(true, 1500, 1080))
    }
    @Test fun expandedY() {
        assertEquals(80, BubbleGeom.expandedY(10, 2400, 80, 270))
        assertEquals(500, BubbleGeom.expandedY(500, 2400, 80, 270))
        assertEquals(1218, BubbleGeom.expandedY(2000, 2400, 80, 270))
        assertEquals(80, BubbleGeom.expandedY(2000, 100, 80, 270))
    }

    private val gesture = BubbleGeom.Insets(top = 80, bottom = 48)      // pasek gestów
    private val buttons = BubbleGeom.Insets(top = 80, bottom = 168)     // 3 przyciski
    private val landscape = BubbleGeom.Insets(left = 80, top = 0, right = 48, bottom = 0)

    @Test fun clampYKeepsIconAboveGestureNav() {
        // ekran 2400, ikonka 150, gest 48 → max Y = 2400-48-150 = 2202
        assertEquals(2202, BubbleGeom.clampY(5000, 150, 2400, gesture))
        assertEquals(80, BubbleGeom.clampY(-20, 150, 2400, gesture))
        assertEquals(400, BubbleGeom.clampY(400, 150, 2400, gesture))
    }

    @Test fun clampYKeepsIconAboveThreeButtonNav() {
        // 2400 - 168 - 150 = 2082
        assertEquals(2082, BubbleGeom.clampY(5000, 150, 2400, buttons))
        assertEquals(80, BubbleGeom.clampY(0, 150, 2400, buttons))
    }

    @Test fun clampXRespectsSideInsetsInLandscape() {
        // 2400 szerokości, ikonka 150, lewo 80, prawo 48 → x w [80, 2400-48-150=2202]
        assertEquals(80, BubbleGeom.clampX(-10, 150, 2400, landscape))
        assertEquals(2202, BubbleGeom.clampX(5000, 150, 2400, landscape))
        assertEquals(200, BubbleGeom.clampX(200, 150, 2400, landscape))
    }

    @Test fun savedPositionUnderNavBarIsCorrected() {
        val savedY = 2300 // prawie na dole 2400, pod paskiem
        val y = BubbleGeom.clampY(savedY, 150, 2400, buttons)
        assertEquals(2082, y)
        assertTrue(BubbleGeom.isOutOfBounds(0, savedY, 150, 150, 1080, 2400, buttons))
        assertFalse(BubbleGeom.isOutOfBounds(0, y, 150, 150, 1080, 2400, buttons))
    }

    @Test fun savedPositionUnderStatusBarIsCorrected() {
        assertEquals(80, BubbleGeom.clampY(0, 150, 2400, gesture))
        assertTrue(BubbleGeom.isOutOfBounds(10, 0, 150, 150, 1080, 2400, gesture))
    }

    @Test fun rotationRecalculatesBounds() {
        // zapis z pionu (Y=2000 na 2400×1080) po obrocie na 1080×2400… tu sprawdzamy nowy ekran 1080 wys.
        val portrait = BubbleGeom.Insets(top = 80, bottom = 168)
        val yPortrait = BubbleGeom.clampY(2000, 150, 2400, portrait)
        assertEquals(2000, yPortrait) // w pionie 2000 jeszcze się mieści (max 2082)
        // ten sam Y na leżąco (wysokość 1080) nie mieści się
        val land = BubbleGeom.Insets(left = 80, top = 0, right = 48, bottom = 0)
        val yLand = BubbleGeom.clampY(yPortrait, 150, 1080, land)
        assertEquals(930, yLand) // 1080-0-150
        assertTrue(BubbleGeom.isOutOfBounds(0, yPortrait, 150, 150, 2400, 1080, land))
    }

    @Test fun snapXUsesInsets() {
        assertEquals(80, BubbleGeom.snapX(false, 150, 2400, landscape))
        assertEquals(2202, BubbleGeom.snapX(true, 150, 2400, landscape))
        // bez wcięć – jak dotychczas
        assertEquals(0, BubbleGeom.snapX(false, 150, 1080))
        assertEquals(930, BubbleGeom.snapX(true, 150, 1080))
    }

    @Test fun clampPosAndNaN() {
        val p = BubbleGeom.clampPos(Float.NaN, Float.NaN, 150, 150, 1080, 2400, gesture)
        assertEquals(0, p.x)
        assertEquals(80, p.y)
        val q = BubbleGeom.clampPos(10, 10, 2000, 2000, 1080, 2400, gesture)
        assertEquals(0, q.x)
        assertEquals(80, q.y)
    }

    @Test fun expandedYUsesNavInset() {
        // top=80, bottom=168 + 90 zapasu
        assertEquals(80, BubbleGeom.expandedY(10, 2400, buttons, 90))
        val maxY = maxOf(80, (2400 * 0.62f).toInt() - (168 + 90))
        assertEquals(maxY, BubbleGeom.expandedY(2000, 2400, buttons, 90))
    }
}
