package dev.omalauncher.ui.files

import dev.omalauncher.linux.GuestEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class FileOrderTest {
    private fun file(
        name: String,
        size: Long = 0,
        modified: Long = 1,
    ) = GuestEntry(name, "/$name", isDir = false, isLink = false, size = size, modified = modified, children = null)

    private fun dir(
        name: String,
        size: Long = 0,
        modified: Long = 1,
    ) = GuestEntry(name, "/$name", isDir = true, isLink = false, size = size, modified = modified, children = null)

    private fun names(
        order: FileOrder,
        vararg entries: GuestEntry,
    ) = order.sorted(entries.toList()).map { it.name }

    @Test fun foldersComeFirstThenNamesByDefault() {
        assertEquals(listOf("a", "Z", "B.txt", "c.txt"), names(FileOrder(), file("c.txt"), dir("Z"), file("B.txt"), dir("a")))
    }

    @Test fun foldersStayFirstWhenNamesAreReversed() {
        assertEquals(listOf("Z", "a", "c.txt", "B.txt"), names(FileOrder(FileSort.NAME, true), file("c.txt"), dir("Z"), file("B.txt"), dir("a")))
    }

    @Test fun datesStartWithTheNewestInFoldersToo() {
        val entries = arrayOf(file("old", modified = 10), dir("before", modified = 5), file("new", modified = 30), dir("after", modified = 20))
        assertEquals(listOf("after", "before", "new", "old"), names(FileOrder(FileSort.MODIFIED), *entries))
        assertEquals(listOf("before", "after", "old", "new"), names(FileOrder(FileSort.MODIFIED, false), *entries))
    }

    @Test fun anUnknownDateIsLastEitherWay() {
        val entries = arrayOf(file("unknown", modified = 0), file("old", modified = 10), file("new", modified = 30))
        assertEquals(listOf("new", "old", "unknown"), names(FileOrder(FileSort.MODIFIED, true), *entries))
        assertEquals(listOf("old", "new", "unknown"), names(FileOrder(FileSort.MODIFIED, false), *entries))
    }

    @Test fun sizesStartWithTheLargestAndLeaveFoldersByName() {
        val entries = arrayOf(file("small", size = 1), dir("b", size = 1), file("large", size = 9), dir("a", size = 4096), dir("c", size = 8192))
        assertEquals(listOf("a", "b", "c", "large", "small"), names(FileOrder(FileSort.SIZE), *entries))
        assertEquals(listOf("a", "b", "c", "small", "large"), names(FileOrder(FileSort.SIZE, false), *entries))
    }

    @Test fun kindsGroupByExtensionWhateverItsCase() {
        val entries = arrayOf(file("b.TXT"), file("z.jpg"), file("README"), file("a.txt"), dir("photos.d"), dir("docs"))
        assertEquals(listOf("docs", "photos.d", "README", "z.jpg", "a.txt", "b.TXT"), names(FileOrder(FileSort.KIND), *entries))
        assertEquals(listOf("docs", "photos.d", "a.txt", "b.TXT", "z.jpg", "README"), names(FileOrder(FileSort.KIND, true), *entries))
    }

    @Test fun tiesGoByNameEitherWay() {
        for (sort in listOf(FileSort.KIND, FileSort.MODIFIED, FileSort.SIZE)) {
            for (descending in listOf(true, false)) {
                assertEquals("$sort $descending", listOf("A", "b", "C"), names(FileOrder(sort, descending), file("C"), file("b"), file("A")))
            }
        }
    }

    @Test fun pickingTheSameSortTurnsItAround() {
        assertEquals(FileOrder(FileSort.NAME, true), FileOrder().picked(FileSort.NAME))
        assertEquals(FileOrder(FileSort.MODIFIED, true), FileOrder(FileSort.NAME, true).picked(FileSort.MODIFIED))
        assertEquals(FileOrder(FileSort.MODIFIED, false), FileOrder(FileSort.MODIFIED).picked(FileSort.MODIFIED))
    }
}
