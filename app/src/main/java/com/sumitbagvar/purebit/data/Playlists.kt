package com.sumitbagvar.purebit.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class Playlist(val id: String, val name: String, val tracks: List<String>)

object Playlists {

    const val FAVOURITES = "fav"
    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("playlists", Context.MODE_PRIVATE) }
    private val _all = MutableStateFlow<List<Playlist>>(emptyList())
    val all: StateFlow<List<Playlist>> = _all

    fun init(context: Context) {
        app = context.applicationContext
        val saved = runCatching {
            val a = JSONArray(prefs.getString("all", "[]"))
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                val t = o.getJSONArray("t")
                Playlist(o.getString("id"), o.getString("n"), List(t.length()) { t.getString(it) })
            }
        }.getOrDefault(emptyList())
        _all.value = if (saved.any { it.id == FAVOURITES }) saved
        else listOf(Playlist(FAVOURITES, "पसंदीदा", emptyList())) + saved
    }

    private fun put(list: List<Playlist>) {
        _all.value = list
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("n", it.name).put("t", JSONArray(it.tracks))) }
        prefs.edit().putString("all", a.toString()).apply()
    }

    fun toggleFavourite(track: String) = change(FAVOURITES) { if (track in it) it - track else listOf(track) + it }

    fun add(playlist: String, track: String) = change(playlist) { if (track in it) it else it + track }

    fun remove(playlist: String, track: String) = change(playlist) { it - track }

    private fun change(id: String, f: (List<String>) -> List<String>) =
        put(_all.value.map { if (it.id == id) it.copy(tracks = f(it.tracks)) else it })

    fun create(name: String, first: String? = null) =
        put(_all.value + Playlist("p" + System.currentTimeMillis(), name.trim(), listOfNotNull(first)))

    fun delete(id: String) = put(_all.value.filter { it.id != id || it.id == FAVOURITES })
}
