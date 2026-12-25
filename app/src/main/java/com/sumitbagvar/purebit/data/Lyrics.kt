package com.sumitbagvar.purebit.data

import android.content.Context
import android.net.Uri
import com.sumitbagvar.purebit.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

object Net {
    class Offline : Exception()

    /** Body on success, null when the server has nothing; throws [Offline] when unreachable. */
    fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.setRequestProperty("User-Agent", "PureBit/${BuildConfig.VERSION_NAME} (https://github.com/sumitbagvar/PureBit)")
            return when (c.responseCode) {
                200 -> c.inputStream.bufferedReader().use { it.readText() }
                404 -> null
                else -> throw Offline()
            }
        } catch (e: java.io.IOException) {
            throw Offline()
        } finally {
            c.disconnect()
        }
    }
}

data class Line(val at: Long, val text: String)
data class Lyrics(val lines: List<Line>, val synced: Boolean)

/** Words come from LRCLIB, asked only when the listener opens the lyrics view. */
object LyricsStore {

    suspend fun find(context: Context, title: String, artist: String, album: String, durationMs: Long): Lyrics? =
        withContext(Dispatchers.IO) {
            val key = "$title|$artist|${durationMs / 1000}".hashCode().toUInt().toString(16)
            val file = File(File(context.cacheDir, "lyrics").apply { mkdirs() }, key)
            if (file.exists()) return@withContext parse(file.readText())
            val body = exact(title, artist, album, durationMs) ?: search(title, artist, durationMs)
            body?.let {
                file.writeText(it)
                parse(it)
            }
        }

    private fun q(s: String) = Uri.encode(s)

    private fun pick(o: JSONObject): String? = listOf("syncedLyrics", "plainLyrics")
        .firstNotNullOfOrNull { k -> if (o.isNull(k)) null else o.optString(k).takeIf { it.isNotBlank() } }

    private fun exact(title: String, artist: String, album: String, ms: Long): String? {
        if (ms <= 0) return null
        val r = Net.get(
            "https://lrclib.net/api/get?track_name=${q(title)}&artist_name=${q(artist)}&album_name=${q(album)}&duration=${ms / 1000}"
        ) ?: return null
        return pick(JSONObject(r))
    }

    private fun search(title: String, artist: String, ms: Long): String? {
        val r = Net.get("https://lrclib.net/api/search?track_name=${q(title)}&artist_name=${q(artist)}") ?: return null
        val a = JSONArray(r)
        return (0 until a.length()).map { a.getJSONObject(it) }
            .filter { ms <= 0 || abs(it.optDouble("duration") - ms / 1000.0) < 6 }
            .sortedBy { it.isNull("syncedLyrics") }
            .firstNotNullOfOrNull { pick(it) }
    }

    private val STAMP = Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")

    fun parse(text: String): Lyrics {
        val timed = ArrayList<Line>()
        for (raw in text.lines()) {
            val marks = STAMP.findAll(raw).toList()
            if (marks.isEmpty()) continue
            val words = raw.substring(marks.last().range.last + 1).trim()
            for (m in marks) {
                val (min, sec, frac) = m.destructured
                val ms = if (frac.isEmpty()) 0 else frac.padEnd(3, '0').take(3).toLong()
                timed.add(Line(min.toLong() * 60000 + sec.toLong() * 1000 + ms, words))
            }
        }
        return if (timed.isNotEmpty()) Lyrics(timed.sortedBy { it.at }, true)
        else Lyrics(text.lines().map { Line(0, it.trim()) }, false)
    }
}
