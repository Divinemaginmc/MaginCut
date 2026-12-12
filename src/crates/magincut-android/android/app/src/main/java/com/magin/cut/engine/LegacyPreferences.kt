package com.magin.cut.engine

import android.content.Context
import com.magin.cut.core.packages

private const val LEGACY_COPIED = "_legacyCopied"

/** Copy earlier settings once, off the main thread. Never overwrite newer values. */
internal fun migrateLegacyPreferences(context: Context) {
    for (group in listOf("settings", "favorites", "presets", "sounds")) {
        val current = context.getSharedPreferences("magincut-$group", Context.MODE_PRIVATE)
        if (current.getBoolean(LEGACY_COPIED, false)) continue
        val old = context.getSharedPreferences("capcraft-$group", Context.MODE_PRIVATE).all
        val edit = current.edit()
        for ((key, value) in old) {
            if (key == LEGACY_COPIED || current.contains(key)) continue
            when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Float -> edit.putFloat(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is String -> edit.putString(key, value)
                is Set<*> -> {
                    val ids = value.filterIsInstance<String>().toSet()
                    edit.putStringSet(key, if (group == "favorites") upgradedFavorites(key, ids) else ids)
                }
            }
        }
        check(edit.putBoolean(LEGACY_COPIED, true).commit()) { "Could not write the $group preferences" }
    }
}

/** Only catalogue IDs belonging to a renamed package change, not other kinds of saved labels. */
private fun upgradedFavorites(kind: String, ids: Set<String>): Set<String> {
    if (kind !in setOf("effect", "filter", "audio", "transition", "generator")) return ids
    val legacy = "capcraft."
    if (ids.none { it.startsWith(legacy) }) return ids
    val installed = packages(kind).mapTo(hashSetOf()) { it.id }
    return ids.mapTo(linkedSetOf()) { id ->
        val new = "magincut.${id.removePrefix(legacy)}"
        if (id.startsWith(legacy) && id !in installed && new in installed) new else id
    }
}
