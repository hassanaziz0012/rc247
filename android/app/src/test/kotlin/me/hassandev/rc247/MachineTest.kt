package me.hassandev.rc247

import me.hassandev.rc247.ui.treemap
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MachineTest {
    private val gb = 1L shl 30
    private val disk = """{"device": "/dev/sda1", "mount": "/home", "start": "/home/h", "total": 100, "used": 95, "free": 5, "low": true, "home": true}"""

    private fun stats(total: Long, idle: Long) = Stats(total, idle, 8, 16 * gb, 4 * gb, emptyList())

    @Test
    fun loadIsTheChangeBetweenReadings() {
        val live = Live.first(stats(1000, 900))
        assertTrue(live.cpu.isEmpty())
        assertEquals(listOf(0.75f), live.next(stats(1100, 925)).cpu)
        assertEquals(0.25f, live.memory.single())
        assertNull(stats(1000, 900).cpuSince(stats(1000, 900)))
        // Restarted in between: the counters began again.
        assertNull(stats(10, 5).cpuSince(stats(1000, 900)))
        assertEquals(Live.HISTORY, (1..200L).fold(live) { l, i -> l.next(stats(1000 + i * 10, 900 + i)) }.cpu.size)
    }

    @Test
    fun readsStatsAndUsage() {
        val stats = parseStats(JSONObject("""{"cpu": {"total": 9, "idle": 5, "cores": 4}, "memory": {"total": 8, "used": 2}, "disks": [$disk]}"""))
        assertEquals("Home disk", stats.disks.single().name)
        assertEquals("Home disk: 5 bytes left of 100 bytes", warning(stats.disks))
        assertNull(warning(stats.disks.map { it.copy(low = false) }))
        val usage = parseUsage(
            JSONObject(
                """{"path": "/home/h", "parent": null, "disk": $disk, "done": true, "total": 7, "more": {"count": 1, "size": 2}, "entries": [
                {"path": "/home/h/.ssh", "size": 4, "used": 1, "folder": true, "locked": "It holds keys or passwords"},
                {"path": "/home/h/a b.iso", "size": 1, "used": 1, "folder": false, "locked": null}]}""",
            ),
        )
        assertNull(usage.parent)
        assertNull(usage.age) // an older agent
        assertEquals(listOf("It holds keys or passwords", null), usage.entries.map { it.locked })
        assertEquals("a b.iso", usage.entries[1].name)
        assertEquals(listOf(usage.entries[1]), Storage("/home/h", usage = usage, selected = setOf("/home/h/a b.iso", "/gone")).chosen)
    }

    @Test
    fun formats() {
        assertEquals(
            listOf("0 bytes", "1 KB", "1.5 GB", "15 GB", "1.0 TB"),
            listOf(0, 1024, gb * 3 / 2, 15 * gb, 1024 * gb).map(::formatSize),
        )
        val day = 86_400L
        assertEquals(
            listOf("today", "yesterday", "5 days ago", "1 month ago", "2 years ago"),
            listOf(0, 1, 5, 31, 800).map { formatAge(0, it * day) },
        )
        assertEquals(
            listOf("Measured just now", "Measured 5 min ago", "Measured 1 hour ago", "Measured 3 hours ago", "Measured yesterday"),
            listOf(5, 300, 3700, 3 * 3600 + 5, day + 5).map { formatMeasured(it) },
        )
    }

    @Test
    fun mapBlocksMatchTheirWeights() {
        val weights = listOf(50f, 20f, 15f, 10f, 4f, 1f)
        val blocks = treemap(weights, 400f, 300f)
        weights.zip(blocks).forEach { (weight, block) ->
            assertEquals(weight / 100 * 400 * 300, block.width * block.height, 1f)
            assertTrue(block.left >= -0.01f && block.top >= -0.01f)
            assertTrue(block.left + block.width <= 400.1f && block.top + block.height <= 300.1f)
        }
        for (a in blocks.indices) for (b in 0 until a) {
            val (x, y) = blocks[a] to blocks[b]
            assertTrue(
                x.left + x.width <= y.left + 0.1f || y.left + y.width <= x.left + 0.1f ||
                    x.top + x.height <= y.top + 0.1f || y.top + y.height <= x.top + 0.1f,
            )
        }
        assertEquals(2, treemap(listOf(0f, 0f), 10f, 10f).size)
    }
}
