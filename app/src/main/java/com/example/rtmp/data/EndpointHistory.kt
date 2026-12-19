package com.example.rtmp.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/** One remembered endpoint: the server address plus the key that was used with it. */
data class SavedEndpoint(val serverUrl: String, val streamKey: String)

/** Ordering rules of the recent list; pure so the JVM tests need no Android runtime. */
object EndpointHistory {

    const val MAX = 8

    /** Moves [endpoint] to the front, replacing a previous key stored for the same address. */
    fun record(list: List<SavedEndpoint>, endpoint: SavedEndpoint): List<SavedEndpoint> {
        if (endpoint.serverUrl.isBlank()) return list
        val rest = list.filterNot { it.serverUrl == endpoint.serverUrl }
        return (listOf(endpoint) + rest).take(MAX)
    }

    /** Drops the entry for [serverUrl]; the list is unchanged when it holds no such address. */
    fun remove(list: List<SavedEndpoint>, serverUrl: String): List<SavedEndpoint> =
        list.filterNot { it.serverUrl == serverUrl }
}

/** Persists the recent list; kept apart from [ConfigStore] so each store owns one concern. */
class EndpointHistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("endpoint_history", Context.MODE_PRIVATE)

    fun load(): List<SavedEndpoint> {
        val raw = prefs.getString(KEY_ENDPOINTS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val serverUrl = item.optString(JSON_SERVER_URL)
                if (serverUrl.isEmpty()) null
                else SavedEndpoint(serverUrl, item.optString(JSON_STREAM_KEY))
            }
        }.getOrDefault(emptyList())
    }

    fun save(endpoints: List<SavedEndpoint>) {
        val array = JSONArray()
        for (endpoint in endpoints) {
            array.put(
                JSONObject()
                    .put(JSON_SERVER_URL, endpoint.serverUrl)
                    .put(JSON_STREAM_KEY, endpoint.streamKey),
            )
        }
        prefs.edit { putString(KEY_ENDPOINTS, array.toString()) }
    }

    private companion object {
        const val KEY_ENDPOINTS = "endpoints"
        const val JSON_SERVER_URL = "u"
        const val JSON_STREAM_KEY = "k"
    }
}