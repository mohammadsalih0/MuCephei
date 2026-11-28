package com.mucephei.app.data.db

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.data.model.NoteLocation
import com.mucephei.app.data.model.NoteTheme
import com.mucephei.app.data.model.OffsetPosition
import com.mucephei.app.data.model.ReactionSticker
import com.mucephei.app.data.model.StickerType
import com.mucephei.app.data.model.ThemePreset
import com.mucephei.app.data.model.TodoProgress
import java.util.UUID

/**
 * Gson builds classes that have required constructor parameters without running their Kotlin defaults, so a note
 * from an old backup (missing "metadata", an unknown sticker or theme name...) used to come back with null inside a
 * non-null field and crash the UI later, on every launch. These readers fill the gaps or drop the one bad item.
 */
private object LenientNoteJson {
    private val HEX = Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

    private fun JsonObject.str(k: String): String? =
        get(k)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asString }.getOrNull() }

    private fun JsonObject.num(k: String): Double? =
        get(k)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble }.getOrNull() }

    private fun JsonElement.obj(): JsonObject? = if (isJsonObject) asJsonObject else null

    private inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } }

    val gson: Gson = GsonBuilder()
        .registerTypeAdapter(MediaItem::class.java, JsonDeserializer<MediaItem?> { json, _, ctx ->
            val o = json.obj() ?: return@JsonDeserializer null
            val type = enumOrNull<MediaItemType>(o.str("type")) ?: return@JsonDeserializer null
            val uri = o.str("uri") ?: return@JsonDeserializer null
            val meta = o.get("metadata")?.takeIf { it.isJsonObject }
                ?.let { runCatching { ctx.deserialize<MediaMetadata>(it, MediaMetadata::class.java) }.getOrNull() }
            MediaItem(id = o.str("id") ?: UUID.randomUUID().toString(), type = type, uri = uri, metadata = meta ?: MediaMetadata())
        })
        .registerTypeAdapter(ReactionSticker::class.java, JsonDeserializer<ReactionSticker?> { json, _, _ ->
            val o = json.obj() ?: return@JsonDeserializer null
            val type = enumOrNull<StickerType>(o.str("stickerType")) ?: return@JsonDeserializer null
            val pos = o.get("position")?.obj()
            ReactionSticker(
                id = o.str("id") ?: UUID.randomUUID().toString(),
                stickerType = type,
                position = OffsetPosition((pos?.num("x") ?: 0.0).toFloat(), (pos?.num("y") ?: 0.0).toFloat()),
                placedBy = o.str("placedBy") ?: "",
                timestamp = o.num("timestamp")?.toLong() ?: System.currentTimeMillis()
            )
        })
        .registerTypeAdapter(NoteTheme::class.java, JsonDeserializer<NoteTheme?> { json, _, _ ->
            val o = json.obj() ?: return@JsonDeserializer null
            val bg = o.str("backgroundColorHex")?.takeIf { HEX.matches(it) } ?: return@JsonDeserializer null
            val surface = o.str("surfaceColorHex")?.takeIf { HEX.matches(it) } ?: return@JsonDeserializer null
            val text = o.str("textColorHex")?.takeIf { HEX.matches(it) } ?: return@JsonDeserializer null
            val accent = o.str("accentColorHex")?.takeIf { HEX.matches(it) } ?: return@JsonDeserializer null
            val dominant = o.get("dominantColorsHex")?.takeIf { it.isJsonArray }?.asJsonArray
                ?.mapNotNull { e -> runCatching { e.asString }.getOrNull()?.takeIf { HEX.matches(it) } }.orEmpty()
            NoteTheme(
                dominantColorsHex = dominant,
                backgroundColorHex = bg,
                surfaceColorHex = surface,
                textColorHex = text,
                accentColorHex = accent,
                customImageUri = o.str("customImageUri"),
                backgroundImageUri = o.str("backgroundImageUri"),
                backgroundBlurRadius = (o.num("backgroundBlurRadius") ?: 0.0).toFloat(),
                // Themes that no longer exist map to a current one instead of becoming null.
                selectedPreset = ThemePreset.fromStored(o.str("selectedPreset"))
            )
        })
        .create()
}

class Converters {
    private val gson = LenientNoteJson.gson

    @TypeConverter
    fun fromTodoProgress(value: TodoProgress?): String {
        return gson.toJson(value ?: TodoProgress())
    }

    @TypeConverter
    fun toTodoProgress(value: String?): TodoProgress {
        if (value.isNullOrBlank()) return TodoProgress()
        return try {
            gson.fromJson(value, TodoProgress::class.java)
        } catch (e: Exception) {
            TodoProgress()
        }
    }

    @TypeConverter
    fun fromMediaItemList(value: List<MediaItem>?): String {
        return gson.toJson(value ?: emptyList<MediaItem>())
    }

    @TypeConverter
    fun toMediaItemList(value: String?): List<MediaItem> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<MediaItem>>() {}.type
        return try {
            (gson.fromJson<List<MediaItem?>>(value, type) ?: emptyList()).filterNotNull()
        } catch (e: Exception) {
            emptyList()
        }
    }

    @TypeConverter
    fun fromStickerList(value: List<ReactionSticker>?): String {
        return gson.toJson(value ?: emptyList<ReactionSticker>())
    }

    @TypeConverter
    fun toStickerList(value: String?): List<ReactionSticker> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<ReactionSticker>>() {}.type
        return try {
            (gson.fromJson<List<ReactionSticker?>>(value, type) ?: emptyList()).filterNotNull()
        } catch (e: Exception) {
            emptyList()
        }
    }

    @TypeConverter
    fun fromNoteTheme(value: NoteTheme?): String? {
        if (value == null) return null
        return gson.toJson(value)
    }

    @TypeConverter
    fun toNoteTheme(value: String?): NoteTheme? {
        if (value.isNullOrBlank()) return null
        return try {
            gson.fromJson(value, NoteTheme::class.java)
        } catch (e: Exception) {
            null
        }
    }

    @TypeConverter
    fun fromStringList(value: List<String>?): String {
        return gson.toJson(value ?: emptyList<String>())
    }

    @TypeConverter
    fun toStringList(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<String>>() {}.type
        return try {
            gson.fromJson(value, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    @TypeConverter
    fun fromNoteLocation(value: NoteLocation?): String? {
        if (value == null) return null
        return gson.toJson(value)
    }

    @TypeConverter
    fun toNoteLocation(value: String?): NoteLocation? {
        if (value.isNullOrBlank()) return null
        return try {
            gson.fromJson(value, NoteLocation::class.java)
        } catch (e: Exception) {
            null
        }
    }
}
