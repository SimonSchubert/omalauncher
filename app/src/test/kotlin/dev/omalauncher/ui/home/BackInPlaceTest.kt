package dev.omalauncher.ui.home

import dev.omalauncher.widgets.Cell
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackInPlaceTest {
    private val cell = Cell(2, 3, 1, 1)

    private fun over(
        page: Int = 1,
        preview: Cell? = cell,
        swapWith: String? = null,
    ) = Arrange().also {
        it.page = page
        it.preview = preview
        it.swapWith = swapWith
    }

    @Test
    fun `an icon let go over its own cell is back in place`() = assertTrue(over().backInPlace(1, cell))

    @Test
    fun `an icon let go over another cell has moved`() = assertFalse(over(preview = Cell(3, 3, 1, 1)).backInPlace(1, cell))

    @Test
    fun `an icon let go over the same cell of another page has moved`() = assertFalse(over(page = 2).backInPlace(1, cell))

    @Test
    fun `an icon let go over another icon has moved`() = assertFalse(over(swapWith = "other").backInPlace(1, cell))

    @Test
    fun `an icon let go where nothing can be put is not back in place`() = assertFalse(over(preview = null).backInPlace(1, cell))
}
