package app.nova.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThemeCodeTest {
    @Test fun roundTrips() {
        for (spec in listOf(ThemeSpec(0x7B5CFF, -1, 6, 24), ThemeSpec(0, 0xFFFFFF, 0, 40), ThemeSpec(0x112233, 0x000000, 8, 28, 1),
            ThemeSpec(0x112233, 0x000000, 8, 28, 13, 0xFF8800, 60, 140, 0x223344), ThemeSpec(1, -1, 2, 3, 7, -1, 100, 100, 0x010203))) {
            assertEquals(spec, ThemeSpec.decode(spec.encode()))
        }
    }

    @Test fun rejectsBadInput() {
        for (bad in listOf("", "FELLAS1;#000000;-;99;1", "FELLAS1;red;-;1;1", "X;#000000;-;1;1", "FELLAS2;#000000;-;1;1", "FELLAS2;#000000;-;1;1;14", "FELLAS3;#000000;-;1;1;1;-;300;100;-", "FELLAS3;#000000;-;1;1;1;-;100;100")) {
            assertNull(ThemeSpec.decode(bad))
        }
    }
}
