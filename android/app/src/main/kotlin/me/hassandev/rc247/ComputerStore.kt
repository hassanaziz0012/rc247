package me.hassandev.rc247

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/** Paired computers, and which one was used last. */
class ComputerStore(context: Context) {
    private val prefs = context.getSharedPreferences("computers", Context.MODE_PRIVATE)

    fun load(): List<Computer> {
        val list = JSONArray(prefs.getString("list", "[]"))
        return List(list.length()) {
            val item = list.getJSONObject(it)
            Computer(item.getString("name"), item.getString("host"), item.getInt("port"), item.getString("token"))
        }
    }

    fun save(computers: List<Computer>) {
        val list = JSONArray()
        computers.forEach {
            list.put(JSONObject().put("name", it.name).put("host", it.host).put("port", it.port).put("token", it.token))
        }
        prefs.edit { putString("list", list.toString()) }
    }

    var selectedHost: String?
        get() = prefs.getString("selected", null)
        set(value) = prefs.edit { putString("selected", value) }
}
