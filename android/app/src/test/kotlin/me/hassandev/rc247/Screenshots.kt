package me.hassandev.rc247

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Opens the real app on a made-up computer and saves PNGs of its screens, with no phone or emulator.
 * Not a real test: skipped unless SHOTS_DIR is set. Use scripts/screenshots.sh.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-420dpi")
class Screenshots {
    @get:Rule val compose = createEmptyComposeRule()

    /** What the made-up computer is running, by folder name. */
    @Volatile private var running = listOf<String>()
    @Volatile private var recents = listOf<String>()

    @Test fun save() {
        val dir = System.getenv("SHOTS_DIR")
        assumeTrue("only for scripts/screenshots.sh", !dir.isNullOrEmpty())
        val only = System.getenv("SHOTS_ONLY").orEmpty()
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        compose.mainClock.autoAdvance = false
        val server = computer()
        val store = ComputerStore(app)

        fun shot(name: String, vararg taps: String, hold: String? = null, paired: Boolean = true, port: Int = server.address.port, opened: () -> Unit = {}) {
            if (only !in name) return
            store.save(if (paired) listOf(Computer("desk", "127.0.0.1", port, "t".repeat(24))) else emptyList())
            RuntimeEnvironment.setQualifiers(if (name.endsWith("dark")) "+night" else "+notnight")
            ActivityScenario.launch(MainActivity::class.java).use {
                settle()
                opened()
                taps.forEach { label -> act(label, SemanticsActions.OnClick) }
                if (hold != null) act(hold, SemanticsActions.OnLongClick)
                captureScreenRoboImage(File(dir, "$name.png"), RoborazziOptions(taskType = RoborazziTaskType.Record))
            }
        }
        try {
            for (theme in listOf("light", "dark")) {
                running = emptyList()
                recents = emptyList()
                shot("pair-$theme", paired = false)
                shot("offline-$theme", port = 9)
                shot("home-$theme")
                // Starts running while the app is open: it has to come into view.
                shot("started-$theme", "Switch computer", "Refresh") { running = listOf("alpha") }
                recents = listOf("quartermaster", "notes/ideas", "blog")
                running = listOf("cold-outreach")
                shot("running-$theme")
                shot("stop-$theme", "Stop cold-outreach")
                shot("starting-$theme", "beta")
                shot("options-$theme", hold = "quartermaster")
                shot("options-running-$theme", hold = "cold-outreach")
                shot("browse-$theme", "Other folder")
                shot("menu-$theme", "Switch computer")
                shot("settings-$theme", "Settings")
                running = listOf("cold-outreach", "alpha", "claude-cloud-agents")
                shot("several-$theme")
            }
        } finally {
            server.stop(0)
        }
    }

    /** Stands in for agent/rc247_agent.py. */
    private fun computer(): HttpServer {
        val home = "/home/sam"
        fun path(name: String) = if (name == "home") home else if ('/' in name) "$home/$name" else "$home/code/$name"
        val projects = listOf(
            "home", "alpha", "beta", "blog", "claude-cloud-agents", "cold-outreach", "focus-tasks", "landing-page",
            "quartermaster", "stronger", "musings", "jumprope", "rambler", "weather-map",
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        fun options(mode: String?, model: String?, effort: String?) =
            JSONObject().put("mode", mode ?: JSONObject.NULL).put("model", model ?: JSONObject.NULL).put("effort", effort ?: JSONObject.NULL)
        fun answer(route: String, body: () -> JSONObject) = server.createContext(route) { call ->
            val bytes = body().toString().toByteArray()
            call.sendResponseHeaders(200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        answer("/v1/state") {
            JSONObject()
                .put("home", home)
                .put("projects", JSONArray(projects.map { JSONObject().put("name", it).put("path", path(it)) }))
                .put("running", JSONArray(running.map { options("auto", "claude-opus-5-5", "high").put("path", path(it)) }))
                .put("recents", JSONArray(recents.map { JSONObject().put("path", path(it)) }))
                .put("saved", JSONObject().put(path("quartermaster"), options("plan", "sonnet", null)))
                .put(
                    "options",
                    JSONObject()
                        .put("mode", JSONArray(listOf("auto", "acceptEdits", "plan", "default", "dontAsk", "bypassPermissions")))
                        .put("model", JSONArray(listOf("opus", "sonnet", "haiku", "fable")))
                        .put("effort", JSONArray(listOf("low", "medium", "high", "xhigh", "max"))),
                )
                .put("defaults", options("auto", "claude-opus-5-5", "high"))
        }
        answer("/v1/folders") {
            JSONObject().put("path", home)
                .put("folders", JSONArray(listOf("code", "Desktop", "Documents", "Downloads", "Music", "notes", "Pictures", "a-rather-long-folder-name")))
        }
        // Never finishes, so the picture shows it starting.
        server.createContext("/v1/start") { Thread.sleep(60_000) }
        server.start()
        return server
    }

    /** Lets requests and animations finish: some real time, and more on Android's and the test's clocks. */
    private fun settle() = repeat(20) {
        Thread.sleep(15)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        compose.mainClock.advanceTimeBy(100)
    }

    private fun act(label: String, action: androidx.compose.ui.semantics.SemanticsPropertyKey<androidx.compose.ui.semantics.AccessibilityAction<() -> Boolean>>) {
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(action) and (hasText(label) or hasContentDescription(label)))
        check(nodes.fetchSemanticsNodes().isNotEmpty()) { "nothing on screen named \"$label\"" }
        nodes[0].performSemanticsAction(action)
        settle()
    }
}
