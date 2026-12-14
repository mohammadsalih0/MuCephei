package com.mucephei.app.util

import android.content.Context
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.repository.NoteRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.firstOrNull

/**
 * Lets other screens (Oasis, for now) add things to a note without fighting the note editor.
 *
 * The editor keeps the note in memory and writes it back when it closes, so a change made straight in the
 * database while the note is open would be overwritten. So:
 *  - the editor reports which note is open ([openNoteId]) and which one was opened last ([lastOpenedId]);
 *  - an append to the OPEN note is handed to the editor through [appends], which merges it into what is on screen;
 *  - an append to any other note goes straight to the database.
 */
object NoteInbox {
    /** What to add to a note. */
    data class Append(val noteId: String, val media: List<MediaItem> = emptyList(), val text: String? = null)

    @Volatile
    var openNoteId: String? = null
        private set

    private val _appends = MutableSharedFlow<Append>(extraBufferCapacity = 16)
    val appends: SharedFlow<Append> = _appends.asSharedFlow()

    private const val PREFS = "note_inbox"
    private const val KEY_LAST = "last_opened_note_id"

    fun lastOpenedId(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST, null)

    /** Called by the editor while a note is on screen. */
    fun noteOpened(context: Context, id: String) {
        openNoteId = id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST, id).apply()
    }

    /** Called by the editor when it leaves the screen (only clears if it is still the same note). */
    fun noteClosed(id: String) {
        if (openNoteId == id) openNoteId = null
    }

    /**
     * Appends to the open note, else to the last opened one, else to the most recently edited one.
     * Returns the note that received it, or null when there are no notes at all.
     */
    suspend fun append(
        context: Context,
        repository: NoteRepository,
        media: List<MediaItem> = emptyList(),
        text: String? = null
    ): Note? {
        val open = openNoteId
        if (open != null) {
            // The editor is showing it: it applies the change itself and saves it.
            val note = repository.getNoteById(open)
            _appends.emit(Append(open, media, text))
            return note ?: Note(id = open, title = "", bodyText = "")
        }
        val target = lastOpenedId(context)?.let { repository.getNoteById(it) }?.takeIf { !it.deleted }
            ?: repository.allNotes.firstOrNull()?.maxByOrNull { it.updatedAt }
            ?: return null
        val updated = target.copy(
            bodyText = mergeText(target.bodyText, text),
            media = target.media + media
        )
        repository.saveNote(updated)
        return updated
    }

    /**
     * Appends to one specific note (used by linked apps, which may only add to notes they created).
     * Same rule as [append]: an open note is changed through its editor, any other straight in the database.
     * Returns null if the note does not exist or was deleted.
     */
    suspend fun appendTo(repository: NoteRepository, noteId: String, text: String?, media: List<MediaItem> = emptyList()): Note? {
        val target = repository.getNoteById(noteId)?.takeIf { !it.deleted } ?: return null
        if (openNoteId == noteId) {
            _appends.emit(Append(noteId, media, text))
            return target
        }
        val updated = target.copy(bodyText = mergeText(target.bodyText, text), media = target.media + media)
        repository.saveNote(updated)
        return updated
    }

    fun mergeText(body: String, text: String?): String =
        if (text.isNullOrBlank()) body else if (body.isBlank()) text else "$body\n\n$text"
}
