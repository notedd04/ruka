package com.example.data.network

import com.example.domain.model.DiscordChannelInfo
import org.json.JSONArray
import org.json.JSONObject

/** Product-level intent guard for ordinary acknowledgements and structural server cleanup. */
object RukaTurnIntentPolicy {
    fun isAcknowledgementOnly(raw: String): Boolean = RukaTurnIntentClassifier.isAcknowledgementOnly(raw)

    fun isStructuralCleanupRequest(raw: String): Boolean = RukaTurnIntentClassifier.isStructuralCleanupRequest(raw)

    fun isKeepOneRequest(raw: String): Boolean = RukaTurnIntentClassifier.isKeepOneRequest(raw)

    fun buildStructuralCleanupActions(
        raw: String,
        channels: List<DiscordChannelInfo>
    ): JSONArray {
        val keepOne = isKeepOneRequest(raw)
        val textChannels = channels.filter { it.type == 0 || it.type == 5 }
        val preservedId = if (keepOne) {
            textChannels.firstOrNull { it.name.equals("general", ignoreCase = true) }?.id
                ?: textChannels.firstOrNull()?.id
        } else null

        val wholeStructure = raw.contains("server structure", ignoreCase = true) ||
            raw.contains("server layout", ignoreCase = true) ||
            raw.contains("clean slate", ignoreCase = true) ||
            raw.contains("whole server", ignoreCase = true)
        val includeChannels = raw.contains("channel", ignoreCase = true) || wholeStructure
        val includeCategories = raw.contains("categor", ignoreCase = true) || wholeStructure
        val actions = JSONArray()
        channels.filter { includeChannels && it.type != 4 && it.id != preservedId }
            .forEach { channel ->
                actions.put(
                    JSONObject()
                        .put("type", "delete_channel")
                        .put("channel_id", channel.id)
                        .put("target_name", channel.name)
                )
            }
        channels.filter { it.type == 4 && includeCategories }
            .forEach { category ->
                actions.put(
                    JSONObject()
                        .put("type", "delete_category")
                        .put("channel_id", category.id)
                        .put("target_name", category.name)
                )
            }
        return actions
    }

    /** Prevents structural cleanup requests from being converted into message purges. */
    fun normalizeModelActions(raw: String, modelActions: JSONArray, liveChannels: List<DiscordChannelInfo>): JSONArray {
        if (isStructuralCleanupRequest(raw)) {
            return buildStructuralCleanupActions(raw, liveChannels)
        }
        if (isAcknowledgementOnly(raw)) return JSONArray()

        val structuralWording = raw.lowercase().let { text ->
            !text.contains("message") &&
                listOf("channel", "category", "categories").any(text::contains) &&
                listOf("delete", "remove", "wipe", "nuke", "clear").any(text::contains)
        }
        if (!structuralWording) return modelActions

        val filtered = JSONArray()
        for (index in 0 until modelActions.length()) {
            val action = modelActions.optJSONObject(index) ?: continue
            val type = action.optString("type", "").lowercase()
            if (type != "purge_messages") filtered.put(action)
        }
        return filtered
    }
}
