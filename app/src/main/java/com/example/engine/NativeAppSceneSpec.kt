package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Declarative native app/game scene schema interpreted directly by Jetpack Compose (M3),
 * Canvas 2D, and OpenGL ES 3.0 without WebView or Dynamic Code Loading (Play compliant).
 */
data class NativeAppSceneSpec(
    val id: String,
    val title: String,
    val runtime: NativeRuntimeKind = NativeRuntimeKind.COMPOSE_UI,
    val subtitle: String = "",
    val controls: List<NativeControlSpec> = emptyList(),
    val entities3d: List<NativeEntity3dSpec> = emptyList(),
    val kotlinSourceFiles: Map<String, String> = emptyMap()
)

enum class NativeRuntimeKind {
    COMPOSE_UI,
    CANVAS_2D,
    OPENGLES_3D
}

data class NativeControlSpec(
    val id: String,
    val kind: String, // button | slider | toggle | card | text
    val label: String,
    val value: String = "",
    val min: Float = 0f,
    val max: Float = 100f
)

data class NativeEntity3dSpec(
    val id: String,
    val shape: String = "cube", // cube | pyramid | sphere_approx
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val scale: Float = 1f,
    val colorHex: Long = 0xFF4F8CFFL,
    val spinSpeed: Float = 1f
)

object NativeAppSceneParser {
    fun parseOrNull(rawJson: String): NativeAppSceneSpec? = runCatching {
        val obj = JSONObject(rawJson.trim())
        val title = obj.optString("title").trim()
        if (title.isBlank()) return@runCatching null
        val runtime = when (obj.optString("runtime", "compose").lowercase()) {
            "gles3", "opengl", "3d", "open_world" -> NativeRuntimeKind.OPENGLES_3D
            "canvas", "canvas_2d", "game", "2d" -> NativeRuntimeKind.CANVAS_2D
            else -> NativeRuntimeKind.COMPOSE_UI
        }
        val controls = buildList {
            val arr = obj.optJSONArray("controls") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                add(
                    NativeControlSpec(
                        id = c.optString("id", "ctrl_$i"),
                        kind = c.optString("kind", "card"),
                        label = c.optString("label", "Control ${i + 1}"),
                        value = c.optString("value"),
                        min = c.optDouble("min", 0.0).toFloat(),
                        max = c.optDouble("max", 100.0).toFloat()
                    )
                )
            }
        }
        val entities = buildList {
            val arr = obj.optJSONArray("entities3d") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val rawColor = e.optString("color", "#4F8CFF").removePrefix("#")
                val colorLong = runCatching { ("FF" + rawColor.takeLast(6)).toLong(16) }.getOrDefault(0xFF4F8CFFL)
                add(
                    NativeEntity3dSpec(
                        id = e.optString("id", "ent_$i"),
                        shape = e.optString("shape", "cube"),
                        x = e.optDouble("x", 0.0).toFloat(),
                        y = e.optDouble("y", 0.0).toFloat(),
                        z = e.optDouble("z", 0.0).toFloat(),
                        scale = e.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 10f),
                        colorHex = colorLong,
                        spinSpeed = e.optDouble("spinSpeed", 1.0).toFloat()
                    )
                )
            }
        }
        NativeAppSceneSpec(
            id = obj.optString("id", "scene_${title.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"),
            title = title,
            runtime = runtime,
            subtitle = obj.optString("subtitle"),
            controls = controls,
            entities3d = entities
        )
    }.getOrNull()
}
