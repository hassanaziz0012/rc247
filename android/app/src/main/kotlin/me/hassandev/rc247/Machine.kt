package me.hassandev.rc247

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** [start] is where looking through it begins: the home folder, on the disk that has it. */
data class Disk(
    val mount: String,
    val start: String,
    val total: Long,
    val used: Long,
    val free: Long,
    val low: Boolean,
) {
    val name: String
        get() = when {
            start != mount -> "Home disk"
            mount == "/" -> "System disk"
            else -> mount.substringAfterLast('/')
        }
    val fraction get() = if (total > 0) used.toFloat() / total else 0f
}

/** One reading. [cpuTotal] and [cpuIdle] only ever count up, so the load is the change between two readings. */
data class Stats(
    val cpuTotal: Long,
    val cpuIdle: Long,
    val cores: Int,
    val memoryTotal: Long,
    val memoryUsed: Long,
    val disks: List<Disk>,
) {
    /** How busy the processor was since [before], from 0 to 1, or null if that can't be told. */
    fun cpuSince(before: Stats): Float? {
        val total = cpuTotal - before.cpuTotal
        if (total <= 0) return null
        return (1f - (cpuIdle - before.cpuIdle).toFloat() / total).coerceIn(0f, 1f)
    }
}

/** The last couple of minutes, oldest first, each from 0 to 1. */
data class Live(val stats: Stats, val cpu: List<Float> = emptyList(), val memory: List<Float> = emptyList()) {
    fun next(now: Stats) = Live(
        now,
        (cpu + listOfNotNull(now.cpuSince(stats))).takeLast(HISTORY),
        (memory + share(now)).takeLast(HISTORY),
    )

    companion object {
        const val HISTORY = 60

        fun first(stats: Stats) = Live(stats, memory = listOf(share(stats)))

        private fun share(stats: Stats) = if (stats.memoryTotal > 0) stats.memoryUsed.toFloat() / stats.memoryTotal else 0f
    }
}

/** Something that takes up space. [locked] is why it can't be deleted from here, or null if it can. */
data class Entry(val path: String, val size: Long, val usedAt: Long, val folder: Boolean, val locked: String?) {
    val name get() = path.substringAfterLast('/')
}

/**
 * What's in a folder, biggest first. While it isn't [done], more is still being found, or older numbers are being
 * replaced. [age] is how many seconds ago it was measured, or null if it's coming in now.
 */
data class Usage(
    val path: String,
    val parent: String?,
    val disk: Disk,
    val done: Boolean,
    val total: Long,
    val entries: List<Entry>,
    val moreCount: Int,
    val moreSize: Long,
    val age: Long? = null,
)

/** The storage screen. [trail] is the folders Back goes through. */
data class Storage(
    val path: String,
    val large: Boolean = false,
    val trail: List<String> = emptyList(),
    val usage: Usage? = null,
    val failure: String? = null,
    val selected: Set<String> = emptySet(),
    val confirming: Boolean = false,
    val deleting: Boolean = false,
) {
    val chosen get() = usage?.entries.orEmpty().filter { it.path in selected }
}

data class Deleted(val paths: Set<String>, val failed: Int, val firstError: String?)

fun parseDisks(json: JSONArray?): List<Disk> = json?.objects().orEmpty().map(::parseDisk)

private fun parseDisk(json: JSONObject) = Disk(
    json.getString("mount"), json.getString("start"), json.getLong("total"), json.getLong("used"),
    json.getLong("free"), json.getBoolean("low"),
)

fun parseStats(json: JSONObject): Stats {
    val cpu = json.getJSONObject("cpu")
    val memory = json.getJSONObject("memory")
    return Stats(
        cpu.getLong("total"), cpu.getLong("idle"), cpu.getInt("cores"),
        memory.getLong("total"), memory.getLong("used"), parseDisks(json.getJSONArray("disks")),
    )
}

fun parseUsage(json: JSONObject): Usage {
    val more = json.getJSONObject("more")
    return Usage(
        path = json.getString("path"),
        parent = json.text("parent"),
        disk = parseDisk(json.getJSONObject("disk")),
        done = json.getBoolean("done"),
        total = json.getLong("total"),
        entries = json.getJSONArray("entries").objects().map {
            Entry(it.getString("path"), it.getLong("size"), it.getLong("used"), it.getBoolean("folder"), it.text("locked"))
        }.distinctBy { it.path },
        moreCount = more.getInt("count"),
        moreSize = more.getLong("size"),
        age = if (json.isNull("age")) null else json.getLong("age"), // older agents don't send it
    )
}

/** "1.4 GB", counted the way `df -h` does. */
fun formatSize(bytes: Long): String {
    val units = listOf("bytes", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1000 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    val decimals = if (unit < 2 || value >= 9.95) 0 else 1
    return String.format(Locale.ROOT, "%.${decimals}f %s", value, units[unit])
}

/** "Measured 3 hours ago", from seconds. */
fun formatMeasured(age: Long): String = "Measured " + when {
    age < 60 -> "just now"
    age < 3600 -> "${age / 60} min ago"
    age < 7200 -> "1 hour ago"
    age < 86_400 -> "${age / 3600} hours ago"
    else -> formatAge(0, age)
}

/** "8 months ago". Both are in seconds. */
fun formatAge(at: Long, now: Long): String {
    val days = (now - at) / 86_400
    fun ago(count: Long, unit: String) = "$count $unit${if (count == 1L) "" else "s"} ago"
    return when {
        days < 1 -> "today"
        days < 2 -> "yesterday"
        days < 30 -> ago(days, "day")
        days < 365 -> ago(days / 30, "month")
        else -> ago(days / 365, "year")
    }
}
