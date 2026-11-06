package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.ui.ClassicListStyles

class ClassicListStylesTest {
    @Test fun legacyIsDefaultAndUnthemed() {
        assertEquals(ClassicListStyles.LEGACY, ClassicListStyles.norm(null))
        assertEquals(ClassicListStyles.LEGACY, ClassicListStyles.norm("nope"))
        assertFalse(ClassicListStyles.isThemed(ClassicListStyles.LEGACY))
        assertNull(ClassicListStyles.palette(ClassicListStyles.LEGACY))
        assertEquals("Dotychczasowy", ClassicListStyles.label(ClassicListStyles.LEGACY))
    }

    @Test fun fourThemedPalettesHaveContrastRoles() {
        for (id in listOf(ClassicListStyles.SAGE, ClassicListStyles.NAVY, ClassicListStyles.TERRACOTTA, ClassicListStyles.GRAPHITE)) {
            assertTrue(ClassicListStyles.isThemed(id))
            val p = ClassicListStyles.palette(id)
            assertNotNull(p)
            // tekst i tło różne (prosty check ARGB)
            assertTrue(p!!.text != p.bg)
            assertTrue(p.accent != 0L)
            assertTrue(ClassicListStyles.label(id).isNotBlank())
        }
        assertEquals("Biel i szałwia", ClassicListStyles.label(ClassicListStyles.SAGE))
        assertEquals("Granat i błękit", ClassicListStyles.label(ClassicListStyles.NAVY))
        assertEquals("Krem i terakota", ClassicListStyles.label(ClassicListStyles.TERRACOTTA))
        assertEquals("Grafit i turkus", ClassicListStyles.label(ClassicListStyles.GRAPHITE))
        assertTrue(ClassicListStyles.palette(ClassicListStyles.SAGE)!!.dark.not())
        assertTrue(ClassicListStyles.palette(ClassicListStyles.NAVY)!!.dark)
        assertTrue(ClassicListStyles.palette(ClassicListStyles.TERRACOTTA)!!.dark.not())
        assertTrue(ClassicListStyles.palette(ClassicListStyles.GRAPHITE)!!.dark)
    }

    @Test fun idsStableFiveChoices() {
        assertEquals(5, ClassicListStyles.ids.size)
        assertEquals(ClassicListStyles.LEGACY, ClassicListStyles.ids.first())
    }
}
