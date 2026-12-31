package com.example.engine

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.ContextCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

data class AioAudioTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val uri: String,
    val artwork: String,
    val source: String,
    val isFullLength: Boolean = false,
    val lyrics: String = "",
    val syncedLyrics: String = "",
    val streamType: String = "audio",
    val badge: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("durationMs", durationMs)
        .put("uri", uri)
        .put("artwork", artwork)
        .put("source", source)
        .put("isFullLength", isFullLength)
        .put("lyrics", lyrics)
        .put("syncedLyrics", syncedLyrics)
        .put("streamType", streamType)
        .put("badge", badge.ifBlank { if (source == "local") "Local" else if (isFullLength) "Full Track" else "Preview" })
}

/**
 * Scans device local audio tracks via Android [MediaStore.Audio] (scoped to audio permission)
 * and resolves online music tracks and synced lyrics across Jamendo (full open tracks),
 * Deezer (HQ preview clips & hi-res art), iTunes Search, and LRCLIB synced lyrics with
 * strict 4-second per-source timeouts.
 */
object MediaLibraryManager {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private val executor = Executors.newFixedThreadPool(4)

    fun audioReadPermission(): String = ""

    fun hasAudioPermission(context: Context): Boolean = false

    fun scanDeviceAudioJson(context: Context, maxTracks: Int = 250): String {
        return JSONObject()
            .put("permissionGranted", false)
            .put("useDocumentPicker", true)
            .put("message", "Select audio files with the system file picker (no broad storage permission needed).")
            .put("tracks", JSONArray())
            .toString()
    }

    /**
     * Searches multi-source online music: Jamendo (full-length streaming tracks),
     * Deezer (high-res art & 30s HQ previews), and iTunes Search with 4-second timeouts.
     */
    fun searchOnlineTracksJson(query: String, jamendoClientId: String = ""): String {
        val clean = query.trim()
        if (clean.isBlank()) {
            return JSONObject().put("query", "").put("tracks", JSONArray()).toString()
        }
        val encodedQuery = URLEncoder.encode(clean, "UTF-8")
        val gatheredTracks = mutableListOf<AioAudioTrack>()
        val seenKeys = mutableSetOf<String>()

        val tasks = mutableListOf<Future<List<AioAudioTrack>>>()

        // 1. Jamendo (Full open tracks, only when user configured a Jamendo Client ID)
        val cleanJamendoClientId = jamendoClientId.trim()
        if (cleanJamendoClientId.isNotEmpty()) {
            tasks.add(executor.submit<List<AioAudioTrack>> {
                val list = mutableListOf<AioAudioTrack>()
                runCatching {
                    val encodedClientId = URLEncoder.encode(cleanJamendoClientId, "UTF-8")
                    val url = "https://api.jamendo.com/v3.0/tracks/?client_id=$encodedClientId&format=json&limit=15&search=$encodedQuery&include=musicinfo&audioformat=mp32"
                    val req = Request.Builder().url(url).header("Accept", "application/json").build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val root = JSONObject(resp.body?.string().orEmpty())
                        val results = root.optJSONArray("results") ?: JSONArray()
                        for (i in 0 until results.length()) {
                            val item = results.optJSONObject(i) ?: continue
                            val audioUrl = item.optString("audio", "").trim()
                            if (audioUrl.isBlank()) continue
                            val id = item.optString("id", "$i")
                            val name = item.optString("name", "Track")
                            val artist = item.optString("artist_name", "Artist")
                            val album = item.optString("album_name", "Jamendo Stream")
                            val durationSec = item.optLong("duration", 180L)
                            val art = item.optString("image", item.optString("album_image", ""))
                            list.add(
                                AioAudioTrack(
                                    id = "jamendo_$id",
                                    title = name,
                                    artist = artist,
                                    album = album,
                                    durationMs = durationSec * 1000L,
                                    uri = audioUrl,
                                    artwork = art,
                                    source = "jamendo",
                                    isFullLength = true,
                                    badge = "Full Track · Jamendo"
                                )
                            )
                        }
                        }
                    }
                }
                list
            })
        }

        // 2. Deezer (HQ previews & high-res artwork)
        tasks.add(executor.submit<List<AioAudioTrack>> {
            val list = mutableListOf<AioAudioTrack>()
            runCatching {
                val url = "https://api.deezer.com/search?q=$encodedQuery&limit=15"
                val req = Request.Builder().url(url).header("Accept", "application/json").build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val data = root.optJSONArray("data") ?: JSONArray()
                        for (i in 0 until data.length()) {
                            val item = data.optJSONObject(i) ?: continue
                            val preview = item.optString("preview", "").trim()
                            if (preview.isBlank()) continue
                            val id = item.optLong("id", i.toLong())
                            val title = item.optString("title", "Track")
                            val artistObj = item.optJSONObject("artist")
                            val albumObj = item.optJSONObject("album")
                            val artist = artistObj?.optString("name", "Artist") ?: "Artist"
                            val album = albumObj?.optString("title", "Single") ?: "Single"
                            val art = albumObj?.optString("cover_medium", albumObj.optString("cover_big", "")) ?: ""
                            val dur = item.optLong("duration", 30L)
                            list.add(
                                AioAudioTrack(
                                    id = "deezer_$id",
                                    title = title,
                                    artist = artist,
                                    album = album,
                                    durationMs = dur * 1000L,
                                    uri = preview,
                                    artwork = art,
                                    source = "deezer",
                                    isFullLength = false,
                                    badge = "HQ Preview · Deezer"
                                )
                            )
                        }
                    }
                }
            }
            list
        })

        // 3. iTunes Search (Apple Music previews)
        tasks.add(executor.submit<List<AioAudioTrack>> {
            val list = mutableListOf<AioAudioTrack>()
            runCatching {
                val url = "https://itunes.apple.com/search?media=music&entity=song&limit=15&term=$encodedQuery"
                val req = Request.Builder().url(url).header("Accept", "application/json").build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val results = root.optJSONArray("results") ?: JSONArray()
                        for (i in 0 until results.length()) {
                            val item = results.optJSONObject(i) ?: continue
                            val previewUrl = item.optString("previewUrl", "").trim()
                            if (previewUrl.isBlank()) continue
                            val trackId = item.optLong("trackId", i.toLong())
                            val art = item.optString("artworkUrl100", "").replace("100x100bb", "300x300bb")
                            list.add(
                                AioAudioTrack(
                                    id = "itunes_$trackId",
                                    title = item.optString("trackName", "Track"),
                                    artist = item.optString("artistName", "Artist"),
                                    album = item.optString("collectionName", "Single"),
                                    durationMs = item.optLong("trackTimeMillis", 30_000L).coerceAtLeast(1000L),
                                    uri = previewUrl,
                                    artwork = art,
                                    source = "itunes",
                                    isFullLength = false,
                                    badge = "Preview · Apple Music"
                                )
                            )
                        }
                    }
                }
            }
            list
        })

        for (task in tasks) {
            runCatching {
                val res = task.get(4200, TimeUnit.MILLISECONDS)
                for (track in res) {
                    val key = "${track.title.lowercase().trim()}|${track.artist.lowercase().trim()}"
                    if (seenKeys.add(key)) {
                        gatheredTracks.add(track)
                    }
                }
            }
        }

        val jsonTracks = JSONArray()
        gatheredTracks.forEach { jsonTracks.put(it.toJson()) }

        return JSONObject()
            .put("query", clean)
            .put("tracks", jsonTracks)
            .put("count", jsonTracks.length())
            .toString()
    }

    /**
     * Resolves synced (LRC) and plain lyrics for a track via LRCLIB with 4s timeout.
     */
    fun resolveLyricsJson(title: String, artist: String): String {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        if (cleanTitle.isBlank()) {
            return JSONObject().put("found", false).put("syncedLyrics", "").put("plainLyrics", "").toString()
        }

        return runCatching {
            val encT = URLEncoder.encode(cleanTitle, "UTF-8")
            val encA = URLEncoder.encode(cleanArtist, "UTF-8")
            val url = "https://lrclib.net/api/get?track_name=$encT&artist_name=$encA"
            val req = Request.Builder().url(url).header("Accept", "application/json").build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    JSONObject().put("found", false).put("syncedLyrics", "").put("plainLyrics", "").toString()
                } else {
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val synced = root.optString("syncedLyrics", "")
                    val plain = root.optString("plainLyrics", "")
                    val isInstrumental = root.optBoolean("instrumental", false)
                    JSONObject()
                        .put("found", synced.isNotBlank() || plain.isNotBlank() || isInstrumental)
                        .put("syncedLyrics", synced)
                        .put("plainLyrics", plain)
                        .put("instrumental", isInstrumental)
                        .toString()
                }
            }
        }.getOrElse {
            JSONObject().put("found", false).put("syncedLyrics", "").put("plainLyrics", "").toString()
        }
    }
}
