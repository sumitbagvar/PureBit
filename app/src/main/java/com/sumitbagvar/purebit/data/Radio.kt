package com.sumitbagvar.purebit.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object Radio {

    data class Station(val channel: Int, val mood: String)
    data class OnAir(val title: String, val artist: String, val album: String, val cover: String, val secondsLeft: Int)

    private fun station(channel: Int, name: String, mood: String, path: String) = Track(
        id = "radio-$channel",
        title = name,
        artist = "Radio Paradise",
        album = mood,
        uri = Uri.parse("https://stream.radioparadise.com/$path"),
        mime = "audio/flac",
        radio = Station(channel, mood)
    )

    val stations = listOf(
        station(0, "Main Mix", "रॉक, इलेक्ट्रॉनिक, सब कुछ थोड़ा-थोड़ा", "flac"),
        station(1, "Mellow Mix", "शांत और धीमे गाने", "mellow-flac"),
        station(2, "Rock Mix", "तेज़ और भारी", "rock-flac"),
        station(3, "Global Mix", "दुनिया भर का संगीत", "global-flac")
    )

    suspend fun onAir(channel: Int): OnAir? = withContext(Dispatchers.IO) {
        runCatching {
            val o = JSONObject(Net.get("https://api.radioparadise.com/api/now_playing?chan=$channel") ?: return@runCatching null)
            OnAir(
                o.optString("title"), o.optString("artist"), o.optString("album"),
                o.optString("cover"), o.optInt("time", 30)
            ).takeIf { it.title.isNotBlank() }
        }.getOrNull()
    }
}
