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

    fun audioReadPermission(): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, audioReadPermission()) == PackageManager.PERMISSION_GRANTED

    fun scanDeviceAudioJson(context: Context, maxTracks: Int = 250): String {
        if (!hasAudioPermission(context)) {
            return JSONObject()
                .put("permissionGranted", false)
                .put("permission", audioReadPermission())
                .put("tracks", JSONArray())
                .toString()
        }

        val tracks = JSONArray()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.IS_MUSIC
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 8000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        val artCacheDir = File(context.cacheDir, "music_art").apply { mkdirs() }

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID).takeIf { it >= 0 } ?: return@use
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)

                var count = 0
                while (cursor.moveToNext() && count < maxTracks) {
                    val id = cursor.getLong(idCol)
                    val title = if (titleCol >= 0) cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Unknown Track" else "Unknown Track"
                    val rawArtist = if (artistCol >= 0) cursor.getString(artistCol).orEmpty().trim() else ""
                    val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbum = if (albumCol >= 0) cursor.getString(albumCol).orEmpty().trim() else ""
                    val album = if (rawAlbum.isBlank() || rawAlbum == "<unknown>") "Single" else rawAlbum
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    // Extract embedded cover lazily only for the first 48 tracks or if already cached
                    val artDataUrl = if (count < 48 || File(artCacheDir, "alb_$albumId.b64").exists()) {
                        resolveAlbumArtDataUrl(context, contentUri, albumId, artCacheDir)
                    } else ""

                    tracks.put(
                        AioAudioTrack(
                            id = "local_$id",
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            uri = contentUri.toString(),
                            artwork = artDataUrl,
                            source = "local",
                            isFullLength = true,
                            badge = "Local Audio"
                        ).toJson()
                    )
                    count++
                }
            }
        }

        return JSONObject()
            .put("permissionGranted", true)
            .put("permission", audioReadPermission())
            .put("tracks", tracks)
            .toString()
    }

    private fun resolveAlbumArtDataUrl(
        context: Context,
        trackUri: Uri,
        albumId: Long,
        artCacheDir: File
    ): String {
        val cacheFile = File(artCacheDir, "alb_$albumId.b64")
        val noneFile = File(artCacheDir, "alb_${albumId}_none")
        if (cacheFile.exists()) {
            return runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrDefault("")
        }
        if (noneFile.exists()) return ""

        var embeddedBytes: ByteArray? = null
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, trackUri)
            embeddedBytes = retriever.embeddedPicture
        }
        runCatching { retriever.release() }

        if (embeddedBytes == null && albumId > 0L) {
            runCatching {
                val artUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"),
                    albumId
                )
                context.contentResolver.openInputStream(artUri)?.use { input ->
                    embeddedBytes = input.readBytes()
                }
            }
        }

        val rawBytes = embeddedBytes
        if (rawBytes == null || rawBytes.isEmpty()) {
            runCatching { noneFile.writeText("0") }
            return ""
        }

        val encoded = runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
                ?: return@runCatching ""
            val maxDim = 160
            val scale = minOf(maxDim.toFloat() / decoded.width.coerceAtLeast(1), maxDim.toFloat() / decoded.height.coerceAtLeast(1), 1f)
            val w = (decoded.width * scale).toInt().coerceAtLeast(32)
            val h = (decoded.height * scale).toInt().coerceAtLeast(32)
            val scaled = if (w != decoded.width || h != decoded.height) {
                Bitmap.createScaledBitmap(decoded, w, h, true).also { decoded.recycle() }
            } else decoded
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 76, baos)
            scaled.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrDefault("")

        if (encoded.isNotBlank()) {
            runCatching { cacheFile.writeText(encoded, Charsets.UTF_8) }
        } else {
            runCatching { noneFile.writeText("0") }
        }
        return encoded
    }

    /**
     * Searches multi-source online music: Jamendo (full-length streaming tracks),
     * Deezer (high-res art & 30s HQ previews), and iTunes Search with 4-second timeouts.
     */
    fun searchOnlineTracksJson(query: String): String {
        val clean = query.trim()
        if (clean.isBlank()) {
            return JSONObject().put("query", "").put("tracks", JSONArray()).toString()
        }
        val encodedQuery = URLEncoder.encode(clean, "UTF-8")
        val gatheredTracks = mutableListOf<AioAudioTrack>()
        val seenKeys = mutableSetOf<String>()

        val tasks = mutableListOf<Future<List<AioAudioTrack>>>()

        // 1. Jamendo (Full open tracks)
        tasks.add(executor.submit<List<AioAudioTrack>> {
            val list = mutableListOf<AioAudioTrack>()
            runCatching {
                val url = "https://api.jamendo.com/v3.0/tracks/?client_id=56d30c95&format=json&limit=15&search=$encodedQuery&include=musicinfo&audioformat=mp32"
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
