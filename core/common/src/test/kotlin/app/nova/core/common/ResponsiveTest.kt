package app.nova.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class ResponsiveTest {
    @Test fun widthClassBoundaries() {
        assertEquals(Responsive.Width.COMPACT, Responsive.widthClass(599))
        assertEquals(Responsive.Width.MEDIUM, Responsive.widthClass(600))
        assertEquals(Responsive.Width.EXPANDED, Responsive.widthClass(840))
    }

    @Test fun columnsStayInRange() {
        assertEquals(3, Responsive.columns(328, 84, 3, 5))
        assertEquals(3, Responsive.columns(200, 84, 3, 5))
        assertEquals(5, Responsive.columns(1400, 84, 3, 5))
    }

    @Test fun ages() {
        val now = 10L * 24 * 3_600_000
        assertEquals(Age(AgeUnit.NOW, 0), ageOf(now + 5_000, now))
        assertEquals(Age(AgeUnit.MINUTES, 59), ageOf(now - 59 * 60_000, now))
        assertEquals(Age(AgeUnit.HOURS, 2), ageOf(now - 2 * 3_600_000, now))
        assertEquals(Age(AgeUnit.DAYS, 6), ageOf(now - 6L * 24 * 3_600_000, now))
        assertEquals(AgeUnit.OLDER, ageOf(0, now).unit)
    }

    @Test fun recentKeepsNewestFirst() {
        assertEquals(listOf("b", "a"), pushRecent(listOf("a", "b", "c"), "b", 2))
    }
}
