package me.hassandev.rc247

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A computer this phone is paired with. */
data class Computer(val name: String, val host: String, val port: Int, val token: String)

/** Options for a server. Null means rc247's default. */
data class Options(val mode: String? = null, val model: String? = null, val effort: String? = null)

data class Project(val name: String, val path: String)

data class Server(val path: String, val options: Options)

data class RemoteState(
    val home: String,
    val projects: List<Project>,
    val running: List<Server>,
    val recents: List<String>,
    val saved: Map<String, Options>,
    val modes: List<String>,
    val models: List<String>,
    val efforts: List<String>,
    val defaults: Options,
    val disks: List<Disk> = emptyList(),
) {
    fun nameOf(path: String): String =
        projects.find { it.path == path }?.name
            ?: if (path == home) "home" else path.substringAfterLast('/')

    /** The path the way a shell prompt shows it. */
    fun shortPath(path: String): String =
        if (path == home || path.startsWith("$home/")) "~" + path.removePrefix(home) else path

    fun isRunning(path: String) = running.any { it.path == path }
}

data class Folders(val path: String, val names: List<String>)

class AgentException(message: String, val code: String) : Exception(message)

/** Reads the code from `rc247 app pair`, or returns null if it isn't one. */
fun parsePairingCode(text: String, anyHost: Boolean = false): Computer? {
    val uri = runCatching { URI(text.trim()) }.getOrNull() ?: return null
    if (uri.scheme != "rc247" || uri.host != "pair") return null
    val query = uri.rawQuery.orEmpty().split('&').associate {
        it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
    }
    val host = query["host"].orEmpty()
    val port = query["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    val token = query["token"].orEmpty()
    if (!token.matches(Regex("[A-Za-z0-9_-]{20,}"))) return null
    if (!anyHost && !isTailscaleAddress(host)) return null
    return Computer(query["name"].orEmpty().ifBlank { host }, host, port, token)
}

/** Tailscale hands out IPv4 addresses from 100.64.0.0/10. */
fun isTailscaleAddress(host: String): Boolean {
    val parts = host.split('.').map { it.toIntOrNull() ?: return false }
    return parts.size == 4 && parts.all { it in 0..255 } && parts[0] == 100 && parts[1] in 64..127
}

/** Talks to agent/rc247_agent.py on a computer. */
class Agent(private val computer: Computer) {
    suspend fun state(): RemoteState = parseState(call("/v1/state"))

    suspend fun folders(path: String, hidden: Boolean): Folders {
        val query = "path=${URLEncoder.encode(path, "UTF-8")}&hidden=${if (hidden) 1 else 0}"
        val json = call("/v1/folders?$query")
        return Folders(json.getString("path"), json.getJSONArray("folders").strings())
    }

    /** Starts a server, or finds the running one, and returns its session's link once there is one. */
    suspend fun start(request: StartRequest): String? {
        val body = JSONObject().put("path", request.path).put("trust", request.trust)
        if (request.options != null) {
            body.put("custom", true).put("remember", request.remember).put("restart", request.restart)
            request.options.mode?.let { body.put("mode", it) }
            request.options.model?.let { body.put("model", it) }
            request.options.effort?.let { body.put("effort", it) }
        }
        return call("/v1/start", body).link()
    }

    suspend fun newSessionLink(path: String): String? =
        call("/v1/link", JSONObject().put("path", path).put("new", true)).link()

    suspend fun stop(path: String) {
        call("/v1/stop", JSONObject().put("path", path))
    }

    suspend fun forget(path: String) {
        call("/v1/forget", JSONObject().put("path", path))
    }

    suspend fun stats(): Stats = newer { parseStats(call("/v1/stats")) }

    /** Answers with what's known so far. The computer goes on measuring by itself, and keeps the result. */
    suspend fun usage(path: String, large: Boolean, fresh: Boolean): Usage = newer {
        val flags = (if (large) "&large=1" else "") + if (fresh) "&fresh=1" else ""
        parseUsage(call("/v1/usage?path=${URLEncoder.encode(path, "UTF-8")}$flags"))
    }

    /** Deletes for good. A big folder takes a while. */
    suspend fun delete(paths: Collection<String>): Deleted {
        val json = call("/v1/delete", JSONObject().put("paths", JSONArray(paths)), waitMs = 15 * 60_000)
        val failed = json.getJSONArray("failed").objects()
        return Deleted(json.getJSONArray("deleted").strings().toSet(), failed.size, failed.firstOrNull()?.getString("error"))
    }

    /** For what older agents don't have. */
    private suspend fun <T> newer(ask: suspend () -> T): T = try {
        ask()
    } catch (e: AgentException) {
        throw if (e.message == "Not found") AgentException("Update rc247 on ${computer.name} to see this", OUTDATED) else e
    }

    private suspend fun call(path: String, body: JSONObject? = null, waitMs: Int = 90_000): JSONObject =
        withContext(Dispatchers.IO) {
            val connection = URL("http://${computer.host}:${computer.port}$path").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 6_000
                // Starting a server waits for its session's link.
                connection.readTimeout = waitMs
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Authorization", "Bearer ${computer.token}")
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val ok = connection.responseCode == 200
                val stream = if (ok) connection.inputStream else connection.errorStream
                val json = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
                if (!ok) {
                    throw AgentException(json.optString("error", "${computer.name} returned an error"), json.optString("code"))
                }
                json
            } catch (e: IOException) {
                throw AgentException("Can't reach ${computer.name}", OFFLINE)
            } catch (e: JSONException) {
                throw AgentException("${computer.name} sent an answer this app doesn't understand", "error")
            } finally {
                connection.disconnect()
            }
        }

    companion object {
        const val OFFLINE = "offline"
        const val UNTRUSTED = "untrusted"
        const val OUTDATED = "outdated"
    }
}

/** [options] null means a plain tap: use whatever is saved for the folder. */
data class StartRequest(
    val path: String,
    val options: Options? = null,
    val remember: Boolean = false,
    val restart: Boolean = false,
    val trust: Boolean = false,
)

/** Lists each folder once, because the home screen crashes on two items with the same path. */
fun parseState(json: JSONObject): RemoteState {
    val options = json.getJSONObject("options")
    val saved = json.getJSONObject("saved")
    return RemoteState(
        home = json.getString("home"),
        projects = json.getJSONArray("projects").objects().map { Project(it.getString("name"), it.getString("path")) }
            .distinctBy { it.path },
        running = json.getJSONArray("running").objects().map { Server(it.getString("path"), it.toOptions()) }
            .distinctBy { it.path },
        recents = json.getJSONArray("recents").objects().map { it.getString("path") }.distinct(),
        saved = saved.keys().asSequence().associateWith { saved.getJSONObject(it).toOptions() },
        modes = options.getJSONArray("mode").strings(),
        models = options.getJSONArray("model").strings(),
        efforts = options.getJSONArray("effort").strings(),
        defaults = json.getJSONObject("defaults").toOptions(),
        disks = parseDisks(json.optJSONArray("disks")), // older agents don't send it
    )
}

internal fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key).ifEmpty { null }

/** Only links to claude.ai are ever opened. */
private fun JSONObject.link(): String? = text("link")?.takeIf { it.startsWith("https://claude.ai/") }

private fun JSONObject.toOptions() = Options(text("mode"), text("model"), text("effort"))

private fun JSONArray.strings() = List(length()) { getString(it) }

internal fun JSONArray.objects() = List(length()) { getJSONObject(it) }
