package me.hassandev.rc247

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import me.hassandev.rc247.ui.monogram
import me.hassandev.rc247.ui.tileShape
import org.junit.Assert.assertEquals
import org.junit.Test

class TileTest {
    @Test fun `letters come from the first two words, or the only one`() {
        assertEquals("CO", monogram("cold-outreach"))
        assertEquals("CC", monogram("claude-cloud-agents"))
        assertEquals("AL", monogram("alpha"))
        assertEquals("CO", monogram(".config"))
        assertEquals("X", monogram("x"))
        assertEquals("~", monogram("..."))
    }

    /** Which corners of each tile are the group's own: top start, top end, bottom end, bottom start. */
    private fun outside(count: Int) = List(count) { index ->
        val shape = tileShape(index, count, columns = 3) as RoundedCornerShape
        listOf(shape.topStart, shape.topEnd, shape.bottomEnd, shape.bottomStart)
            .joinToString("") { if (it == CornerSize(28.dp)) "O" else "." }
    }

    @Test fun `only the outside corners of a group are round`() {
        assertEquals(listOf("OOOO"), outside(1))
        assertEquals(listOf("O..O", ".OO."), outside(2))
        assertEquals(listOf("O...", "....", ".OO.", "...O", "..O."), outside(5))
        assertEquals(listOf("O...", "....", ".O..", "...O", "....", "..O."), outside(6))
    }
}
