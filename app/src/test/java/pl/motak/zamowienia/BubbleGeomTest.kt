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
}
