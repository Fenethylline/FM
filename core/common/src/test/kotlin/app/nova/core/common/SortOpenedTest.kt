package app.nova.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class SortOpenedTest {
    @Test fun recentlyOpenedFirstThenNeverOpened() {
        val list = listOf(
            FileEntry("never", false, 1, 1),
            FileEntry("old", false, 1, 1, openedRank = 5),
            FileEntry("new", false, 1, 1, openedRank = 0),
        )
        assertEquals(listOf("new", "old", "never"), list.sortedFor(SortKey.OPENED).map { it.name })
        assertEquals(listOf("never", "old", "new"), list.sortedFor(SortKey.OPENED, false).map { it.name })
    }
}
