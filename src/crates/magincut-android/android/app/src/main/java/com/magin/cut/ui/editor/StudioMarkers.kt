package com.magin.cut.ui.editor

import org.json.JSONArray
import org.json.JSONObject

internal const val STUDIO_MARKERS = "maginCutMarkers"
internal data class StudioMarker(val atUs: Long, val name: String)
internal const val MAX_STUDIO_MARKERS = 256
internal const val MAX_MARKER_NAME = 48

internal fun decodeStudioMarkers(json: String): List<StudioMarker> = runCatching {
    val array = JSONArray(json)
    (0 until minOf(array.length(), MAX_STUDIO_MARKERS)).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val time = item.optLong("atUs", -1L)
        val name = item.optString("name").trim().take(MAX_MARKER_NAME)
        if (time >= 0L && name.isNotEmpty()) StudioMarker(time, name) else null
    }.distinctBy { it.atUs }.sortedBy { it.atUs }
}.getOrDefault(emptyList())

internal fun markerCommand(markers: List<StudioMarker>): String = JSONObject()
    .put("op", "setTimelineExtra")
    .put("key", STUDIO_MARKERS)
    .put("value", if (markers.isEmpty()) JSONObject.NULL else JSONArray().apply {
        markers.sortedBy { it.atUs }.forEach { put(JSONObject().put("atUs", it.atUs).put("name", it.name)) }
    }).toString()
