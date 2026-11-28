package com.mucephei.app.util

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Reading JSON that was saved by an earlier build or restored from a backup.
 *
 * Release builds shrink the code, and Gson stores whatever the fields are called at that moment: the same data was
 * written as {"url":..} by one build and {"b":..} by another. Gson also builds classes with required constructor
 * parameters without running their Kotlin defaults, so a key it did not recognise left a "non-null" field null and
 * crashed the screen that showed it. These readers accept every name an item has been saved under, fill gaps with
 * defaults, and drop only the single item that is unusable.
 */
private fun JsonObject.field(names: Array<out String>): JsonElement? {
    for (n in names) {
        val e = get(n)
        if (e != null && !e.isJsonNull) return e
    }
    return null
}

fun JsonObject.jString(vararg names: String): String? =
    field(names)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asString }.getOrNull() }

fun JsonObject.jLong(vararg names: String): Long? =
    field(names)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble.toLong() }.getOrNull() }

fun JsonObject.jInt(vararg names: String): Int? = jLong(*names)?.toInt()

fun JsonObject.jBool(vararg names: String): Boolean? =
    field(names)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() }

fun JsonObject.jStrings(vararg names: String): List<String>? =
    field(names)?.takeIf { it.isJsonArray }?.asJsonArray
        ?.mapNotNull { e -> if (e.isJsonPrimitive) runCatching { e.asString }.getOrNull() else null }

/**
 * Parses a JSON array and maps each object with [item] (return null to drop an item). Returns null when the text is
 * not a JSON array at all, so the caller can fall back to its own default.
 */
fun <T> parseJsonList(json: String?, item: (JsonObject) -> T?): List<T>? {
    if (json.isNullOrBlank()) return null
    return try {
        val root = JsonParser.parseString(json)
        if (!root.isJsonArray) return null
        root.asJsonArray.mapNotNull { el ->
            if (!el.isJsonObject) null else try { item(el.asJsonObject) } catch (_: Exception) { null }
        }
    } catch (_: Exception) {
        null
    }
}
