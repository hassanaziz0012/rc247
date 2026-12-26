package me.hassandev.rc247

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentTest {
    private val token = "abcdefghijklmnopqrstuvwxyz-_0123456789"

    @Test
    fun readsPairingCode() {
        assertEquals(
            Computer("my pc", "100.101.2.3", 7247, token),
            parsePairingCode(" rc247://pair?name=my+pc&host=100.101.2.3&port=7247&token=$token\n"),
        )
    }

    @Test
    fun rejectsOtherCodes() {
        listOf(
            "https://example.com",
            "rc247://pair?name=x&host=100.101.2.3&port=7247&token=short",
            "rc247://pair?name=x&host=100.101.2.3&port=99999&token=$token",
            "rc247://pair?name=x&host=evil.example&port=7247&token=$token",
            "rc247://pair?name=x&host=100.128.0.1&port=7247&token=$token",
            "not a code",
        ).forEach { assertNull(it, parsePairingCode(it)) }
    }

    @Test
    fun readsState() {
        val state = parseState(
            JSONObject(
                """{"host": "arch", "home": "/home/h", "projects": [{"name": "alpha", "path": "/home/h/code/alpha"}],
                "running": [{"id": "alpha", "path": "/home/h/code/alpha", "mode": "", "model": "opus", "effort": "low"}],
                "recents": [{"path": "/home/h/Notes", "at": 1}], "saved": {"/home/h/Notes": {"model": "haiku"}},
                "options": {"mode": ["auto"], "model": ["opus"], "effort": ["low"]},
                "defaults": {"mode": "auto", "model": "claude-opus-5-5", "effort": "medium"}}""",
            ),
        )
        assertEquals(Options(null, "opus", "low"), state.running.single().options)
        assertEquals(Options(model = "haiku"), state.saved["/home/h/Notes"])
        assertEquals("alpha", state.nameOf("/home/h/code/alpha"))
        assertEquals("Notes", state.nameOf("/home/h/Notes"))
        assertEquals("home", state.nameOf("/home/h"))
        assertEquals("~/Notes", state.shortPath("/home/h/Notes"))
        assertEquals("/home/hassan", state.shortPath("/home/hassan"))
    }

    @Test
    fun listsRepeatedFoldersOnce() {
        val project = """{"name": "alpha", "path": "/home/h/code/alpha"}"""
        val server = """{"id": "alpha", "path": "/home/h/code/alpha", "mode": "", "model": "", "effort": ""}"""
        val recent = """{"path": "/home/h/Notes", "at": 1}"""
        val state = parseState(
            JSONObject(
                """{"home": "/home/h", "projects": [$project, $project], "running": [$server, $server],
                "recents": [$recent, $recent], "saved": {},
                "options": {"mode": [], "model": [], "effort": []},
                "defaults": {"mode": "auto", "model": "opus", "effort": "medium"}}""",
            ),
        )
        assertEquals(listOf(Project("alpha", "/home/h/code/alpha")), state.projects)
        assertEquals(listOf("/home/h/code/alpha"), state.running.map { it.path })
        assertEquals(listOf("/home/h/Notes"), state.recents)
    }
}
