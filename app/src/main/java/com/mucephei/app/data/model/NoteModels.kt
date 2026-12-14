package com.mucephei.app.data.model

import java.util.UUID

enum class MediaItemType { PHOTO, AUDIO, VIDEO, DOCUMENT, DRAWING, LINK }

data class MediaMetadata(
    val title: String? = null,
    val durationSec: Long? = null, // For audio/video
    val aspectRatio: Float? = null,
    val thumbnailUri: String? = null,
    val fileName: String? = null,
    val fileSize: Long? = null,
    val mimeType: String? = null,
    val transcript: String? = null,
    /** What the picture shows, in words. Used as its content description for screen readers. Null for most media. */
    val description: String? = null,
)

data class MediaItem(
    val id: String = UUID.randomUUID().toString(),
    val type: MediaItemType,
    val uri: String, // Local storage file path or URI
    val metadata: MediaMetadata = MediaMetadata()
)

enum class StickerType {
    JOY,
    HURT,
    FRUSTRATED,
    AMAZED,
    EXCITED,
    TOUCHED,
    ANXIOUS,
    BREWING,
    SEED,
    POLISHED,
    ACTION_REQUIRED,
    PRIVATE_PERSONAL,
    SEEN,
    NEEDS_DISCUSSION,
    LOVED,
    AGREED,
    // Legacy fallbacks
    STAR, SPARK, PIN, HEART, COFFEE, FIRE, LAUGH, FLOWER, MOON, THUMBS_UP, CLAP, CROWN, CUSTOM_SVG
}

/**
 * The built-in themes (four originals and the eight time-of-day ones), each a full scene (sky, light, silhouettes) under frosted glass.
 * [CUSTOM_IMAGE] is not listed in Settings: it marks a palette extracted from a wallpaper.
 */
enum class ThemePreset {
    DESERT_DAWN,
    WINTER,
    TWILIGHT_GRADIENT,
    STARRY_NIGHT,
    SUNRISE,
    SUNSET,
    DUSK,
    BLUE_HOUR,
    DAYLIGHT,
    NIGHT,
    OASIS,
    SPRING,
    /** Shown as "Canyon". The stored name stays SANDS so saved themes and backups keep working. */
    SANDS,
    AURORA,
    TOWERING_SANDS,
    FIREFLIES,
    FARMHOUSE,
    /** Toys in the ashes of a burnt wooden house, seen through old film. */
    USHIRO,
    CUSTOM_IMAGE,

    // ── "Gradient" category: calm colour themes with no scenery (see GradientThemes). Appended after
    // CUSTOM_IMAGE so nothing that came before changes. Stored by name, like the others.
    LIQUID_JADE,
    MIDNIGHT_INK,
    LAVENDER_HAZE,
    TIDEPOOL,
    ROSE_SMOKE,
    HONEY_DUSK,
    SLATE_MIST,
    OPAL_DRIFT,
    /** The only light theme of the Gradient category (dark text). */
    PEARL_MILK;

    companion object {
        val DEFAULT = OASIS

        /** The themes of the "Gradient" category, in the order Settings shows them. */
        val GRADIENT: List<ThemePreset> = listOf(
            LIQUID_JADE, MIDNIGHT_INK, LAVENDER_HAZE, TIDEPOOL, ROSE_SMOKE,
            HONEY_DUSK, SLATE_MIST, OPAL_DRIFT, PEARL_MILK
        )

        /** Gradient themes that are already dark, so "Auto switch theme" has no reason to swap them out after dark. */
        val DARK_GRADIENT: List<ThemePreset> = GRADIENT - PEARL_MILK

        /**
         * Reads a stored theme name (preferences, backups, older notes). Themes from before the
         * glass engine no longer exist; they are mapped to the closest current one by mood.
         */
        fun fromStored(name: String?): ThemePreset = when (name) {
            "DESERT_DAWN", "SUNSET_WARMTH", "DEFAULT_LIGHT" -> DESERT_DAWN
            // Blazing Noon was replaced by Winter; people who had it (or its older ancestors) land on the new one.
            "WINTER", "BLAZING_NOON", "LIGHT_GLASS", "OCEAN_BREEZE" -> WINTER
            "TWILIGHT_GRADIENT", "LAVENDER_DREAM" -> TWILIGHT_GRADIENT
            "STARRY_NIGHT", "DEFAULT_DARK", "AMOLED_BLACK", "FOREST_MIST", "DARK_GLASS", "SHINING_STARS_GLASS" -> STARRY_NIGHT
            "SUNRISE" -> SUNRISE
            "SUNSET" -> SUNSET
            "DUSK" -> DUSK
            "BLUE_HOUR" -> BLUE_HOUR
            "DAYLIGHT" -> DAYLIGHT
            "NIGHT" -> NIGHT
            "OASIS" -> OASIS
            "SPRING" -> SPRING
            "SANDS" -> SANDS
            "AURORA" -> AURORA
            "TOWERING_SANDS" -> TOWERING_SANDS
            "FIREFLIES" -> FIREFLIES
            "FARMHOUSE" -> FARMHOUSE
            "USHIRO" -> USHIRO
            "CUSTOM_IMAGE" -> CUSTOM_IMAGE
            "LIQUID_JADE" -> LIQUID_JADE
            "MIDNIGHT_INK" -> MIDNIGHT_INK
            "LAVENDER_HAZE" -> LAVENDER_HAZE
            "TIDEPOOL" -> TIDEPOOL
            "ROSE_SMOKE" -> ROSE_SMOKE
            "HONEY_DUSK" -> HONEY_DUSK
            "SLATE_MIST" -> SLATE_MIST
            "OPAL_DRIFT" -> OPAL_DRIFT
            "PEARL_MILK" -> PEARL_MILK
            else -> DEFAULT
        }
    }
}

data class OffsetPosition(val x: Float, val y: Float)

data class ReactionSticker(
    val id: String = UUID.randomUUID().toString(),
    val stickerType: StickerType,
    val position: OffsetPosition,
    val placedBy: String, // User ID
    val timestamp: Long = System.currentTimeMillis()
)

data class NoteTheme(
    val dominantColorsHex: List<String>, // 2-3 extracted Hex strings
    val backgroundColorHex: String,
    val surfaceColorHex: String,
    val textColorHex: String,
    val accentColorHex: String,
    val customImageUri: String? = null, // Source image for palette extraction
    val backgroundImageUri: String? = null, // Actual displayed wallpaper behind content
    val backgroundBlurRadius: Float = 0f, // 0..25 dp blur
    val selectedPreset: ThemePreset = ThemePreset.DESERT_DAWN
)

data class TodoProgress(val total: Int = 0, val completed: Int = 0)

data class NoteLocation(
    val latitude: Double,
    val longitude: Double,
    val placeName: String? = null
)

data class Note(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val bodyText: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isFinished: Boolean = false, // Controls visual draft shading/opacity
    val isPrivate: Boolean = true, // If true, note is NOT synced over P2P
    val isPinned: Boolean = false, // If true, note is pinned at the top of the feed list
    val isFavorite: Boolean = false, // If true, note is favorited (flower tab 🌸)
    val todoProgress: TodoProgress = TodoProgress(),
    val media: List<MediaItem> = emptyList(),
    val stickers: List<ReactionSticker> = emptyList(),
    val theme: NoteTheme? = null,
    val location: NoteLocation? = null, // V1.1 Geotag location metadata
    val version: Long = 1L, // Incrementing counter for CRDT/LWW resolution
    val deleted: Boolean = false,
    // Nullable on purpose: notes from older backups / peers (Gson skips defaults) arrive with null here.
    val tags: List<String>? = null,
    val folder: String? = null, // Folder name; notes with the same name are grouped together
    /** Package name of the app this note was shared from (e.g. "com.zhiliaoapp.musically"); null for notes written here. */
    val sourceApp: String? = null
)

val Note.tagList: List<String> get() = tags ?: emptyList()

/**
 * Peer-to-Peer delta payload for CRDT state updates
 */
data class NoteDelta(
    val noteId: String,
    val updatedNote: Note,
    val timestamp: Long = System.currentTimeMillis(),
    val senderDeviceId: String
)

/**
 * Real-time active remote cursor position for P2P co-op canvas drawing
 */
data class RemoteCursorPosition(
    val peerId: String,
    val noteId: String,
    val x: Float,
    val y: Float,
    val isDrawing: Boolean = false,
    val strokeColorHex: String = "#7C9885"
)

/** Notes created from AI output (Haven, Ask AI, AI Actions) land in this Capsule folder unless told otherwise. */
const val HAVEN_AI_FOLDER = "Haven AI"
