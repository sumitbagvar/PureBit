package com.sumitbagvar.purebit.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object Radio {

    data class Station(val channel: Int, private val hi: String, private val en: String) {
        val mood get() = tr(hi, en)
    }

    data class OnAir(val title: String, val artist: String, val album: String, val cover: String, val secondsLeft: Int)

    private fun station(channel: Int, name: String, hi: String, en: String, path: String) = Track(
        id = "radio-$channel",
        title = name,
        artist = "Radio Paradise",
        album = "",
        uri = Uri.parse("https://stream.radioparadise.com/$path"),
        mime = "audio/flac",
        radio = Station(channel, hi, en)
    )

    val stations = listOf(
        station(0, "Main Mix", "रॉक, इलेक्ट्रॉनिक, सब कुछ थोड़ा-थोड़ा", "Rock, electronica, a bit of everything", "flac"),
        station(1, "Mellow Mix", "शांत और धीमे गाने", "Calm and slow", "mellow-flac"),
        station(2, "Rock Mix", "तेज़ और भारी", "Fast and heavy", "rock-flac"),
        station(3, "Global Mix", "दुनिया भर का संगीत", "Music from around the world", "global-flac")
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
