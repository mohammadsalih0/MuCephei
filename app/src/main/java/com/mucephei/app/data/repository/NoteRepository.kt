package com.mucephei.app.data.repository

import com.mucephei.app.util.checklistProgress
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.mucephei.app.data.db.NoteDao
import com.mucephei.app.data.db.NoteEntity
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.data.model.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class NoteRepository(
    private val context: Context,
    private val noteDao: NoteDao
) {
    val mediaDirectory: File by lazy {
        val dir = try { context.filesDir } catch (_: Exception) { null }
        if (dir != null) {
            File(dir, "mucephei_media").apply { if (!exists()) mkdirs() }
        } else {
            File(context.cacheDir, "mucephei_media").apply { if (!exists()) mkdirs() }
        }
    }

    val allNotes: Flow<List<Note>> = noteDao.getAllActiveNotes().map { entities ->
        entities.map { it.toNote() }
    }

    fun searchNotes(query: String): Flow<List<Note>> = noteDao.searchNotes(query).map { entities ->
        entities.map { it.toNote() }
    }

    fun getNotesByStatus(isFinished: Boolean): Flow<List<Note>> = noteDao.getNotesByStatus(isFinished).map { entities ->
        entities.map { it.toNote() }
    }

    fun getNoteByIdFlow(id: String): Flow<Note?> = noteDao.getNoteByIdFlow(id).map { it?.toNote() }

    suspend fun getNoteById(id: String): Note? = withContext(Dispatchers.IO) {
        noteDao.getNoteById(id)?.toNote()
    }

    suspend fun saveNote(note: Note) {
        val updatedNote = note.copy(
            updatedAt = System.currentTimeMillis(),
            version = note.version + 1,
            todoProgress = checklistProgress(note.bodyText)
        )
        noteDao.insertOrUpdate(NoteEntity.fromNote(updatedNote))
        try { onNoteSaved?.invoke(updatedNote) } catch (_: Exception) { }
    }

    /** Called after every normal save (not the quiet ones). Used to keep AI interest tags up to date. */
    @Volatile
    var onNoteSaved: ((Note) -> Unit)? = null

    /**
     * Saves without touching updatedAt, so small in-place edits (ticking a checklist box in the
     * feed) don't make the note jump to the top. The version still increments so P2P sync
     * treats it as a newer revision.
     */
    suspend fun saveNoteQuietly(note: Note) {
        val updatedNote = note.copy(
            version = note.version + 1,
            todoProgress = checklistProgress(note.bodyText)
        )
        noteDao.insertOrUpdate(NoteEntity.fromNote(updatedNote))
    }

    /** Where AI-generated text sent to Capsule lands. */
    companion object {
        const val HAVEN_AI_FOLDER = "Haven AI"

        /** Brainstorming sessions are filed here automatically. */
        const val BRAINSTORM_FOLDER = "Brainstorming"

        /** Where notes created by a linked app (Cosmoscope) land unless it names another folder. */
        const val OBSERVING_FOLDER = "Observing log"
    }

    /**
     * Saves AI-generated [text] into the "Haven AI" folder. Folders only exist as a name on their
     * notes (see [Note.folder]), so the folder is "created" simply by the first note carrying it.
     *
     * With [appendToLast] the text is added to the most recently updated note in that folder; if the
     * folder has no notes yet a new one is created. Returns the saved note and whether it was appended.
     */
    suspend fun saveToHavenAiFolder(title: String, text: String, appendToLast: Boolean): Pair<Note, Boolean> =
        withContext(Dispatchers.IO) {
            val last = if (appendToLast) {
                allNotes.first()
                    .filter { it.folder.equals(HAVEN_AI_FOLDER, ignoreCase = true) }
                    .maxByOrNull { it.updatedAt }
            } else null

            if (last != null) {
                // Under its own heading, so several appended conversations stay distinguishable.
                val updated = last.copy(bodyText = "${last.bodyText.trimEnd()}\n\n### $title\n\n$text")
                saveNote(updated)
                updated to true
            } else {
                val created = Note(
                    title = title.ifBlank { "Ask AI" },
                    bodyText = text,
                    folder = HAVEN_AI_FOLDER
                )
                saveNote(created)
                created to false
            }
        }

    /**
     * Saves a finished brainstorming session as a note in the "Brainstorming" folder (created by this first note).
     * [media] are the images that were fetched for it; they are already files in [mediaDirectory].
     */
    suspend fun saveBrainstormNote(title: String, body: String, media: List<MediaItem>, tags: List<String>): Note =
        withContext(Dispatchers.IO) {
            val note = Note(
                title = title.ifBlank { "Brainstorm" },
                bodyText = body,
                media = media,
                tags = tags.ifEmpty { null },
                folder = BRAINSTORM_FOLDER
            )
            saveNote(note)
            note
        }

    /** Set by the feed before opening a blank note, so the new note starts inside the current folder. */
    @Volatile
    var pendingNewNoteFolder: String? = null

    fun consumePendingNewNoteFolder(): String? {
        val folder = pendingNewNoteFolder
        pendingNewNoteFolder = null
        return folder
    }

    suspend fun moveToFolder(noteIds: Collection<String>, folder: String?) = withContext(Dispatchers.IO) {
        val name = folder?.trim()?.takeIf { it.isNotEmpty() }
        val now = System.currentTimeMillis()
        noteIds.toList().chunked(500).forEach { chunk -> noteDao.setFolder(chunk, name, now) }
    }

    suspend fun renameFolder(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        val name = newName.trim()
        if (name.isNotEmpty()) noteDao.renameFolder(oldName, name, System.currentTimeMillis())
    }

    suspend fun disbandFolder(name: String) = withContext(Dispatchers.IO) {
        noteDao.renameFolder(name, null, System.currentTimeMillis())
    }

    suspend fun softDeleteNote(id: String) {
        noteDao.softDelete(id)
    }

    fun queryOriginalFileName(uri: Uri): String {
        var name = "attachment_${System.currentTimeMillis()}"
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        name = cursor.getString(idx) ?: name
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (name == "attachment_${System.currentTimeMillis()}" && uri.lastPathSegment != null) {
            name = uri.lastPathSegment ?: name
        }
        return name
    }

    /**
     * Reliably attach an image to a note by copying it to local app media directory.
     * The first file keeps its exact original name; a later file with the same name gets a short suffix
     * (see [com.mucephei.app.util.MediaNames]) so one attachment can never replace another.
     */
    suspend fun attachImage(note: Note, imageUri: Uri): Note = withContext(Dispatchers.IO) {
        var localFilePath: String = imageUri.toString()
        var aspectRatio = 1.0f
        val originalName = queryOriginalFileName(imageUri)

        try {
            val destFile = com.mucephei.app.util.MediaNames.uniqueTarget(mediaDirectory, originalName)

            context.contentResolver.openInputStream(imageUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }

            if (destFile.exists() && destFile.length() > 0) {
                localFilePath = destFile.absolutePath
                // Bounds only: never decode a whole photo just to learn its shape.
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(destFile.absolutePath, bounds)
                if (bounds.outHeight > 0 && bounds.outWidth > 0) {
                    aspectRatio = bounds.outWidth.toFloat() / bounds.outHeight.toFloat()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val mediaItem = MediaItem(
            type = MediaItemType.PHOTO,
            uri = localFilePath,
            metadata = MediaMetadata(
                title = originalName,
                fileName = originalName,
                aspectRatio = aspectRatio
            )
        )

        val updatedNote = note.copy(
            media = note.media + mediaItem,
            updatedAt = System.currentTimeMillis()
        )
        saveNote(updatedNote)
        updatedNote
    }

    /**
     * Reliably attach a video to a note, preserving its exact original file name.
     */
    suspend fun attachVideo(note: Note, videoUri: Uri): Note = withContext(Dispatchers.IO) {
        var localFilePath: String = videoUri.toString()
        var thumbPath: String? = null
        val originalName = queryOriginalFileName(videoUri)

        try {
            val destFile = com.mucephei.app.util.MediaNames.uniqueTarget(mediaDirectory, originalName)
            context.contentResolver.openInputStream(videoUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (destFile.exists() && destFile.length() > 0) {
                localFilePath = destFile.absolutePath
                try {
                    val retriever = android.media.MediaMetadataRetriever()
                    retriever.setDataSource(destFile.absolutePath)
                    val bitmap = retriever.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    retriever.release()
                    if (bitmap != null) {
                        val thumbFile = File(mediaDirectory, "thumb_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(thumbFile).use { out ->
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
                        }
                        if (thumbFile.exists() && thumbFile.length() > 0) {
                            thumbPath = thumbFile.absolutePath
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val mediaItem = MediaItem(
            type = MediaItemType.VIDEO,
            uri = localFilePath,
            metadata = MediaMetadata(
                title = originalName,
                fileName = originalName,
                thumbnailUri = thumbPath
            )
        )

        val updatedNote = note.copy(
            media = note.media + mediaItem,
            updatedAt = System.currentTimeMillis()
        )
        saveNote(updatedNote)
        updatedNote
    }

    /**
     * Reliably attach a document to a note, preserving its exact original file name.
     */
    suspend fun attachDocument(note: Note, docUri: Uri): Note = withContext(Dispatchers.IO) {
        var localFilePath: String = docUri.toString()
        val originalName = queryOriginalFileName(docUri)

        try {
            val destFile = com.mucephei.app.util.MediaNames.uniqueTarget(mediaDirectory, originalName)
            context.contentResolver.openInputStream(docUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (destFile.exists() && destFile.length() > 0) {
                localFilePath = destFile.absolutePath
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val mediaItem = MediaItem(
            type = MediaItemType.DOCUMENT,
            uri = localFilePath,
            metadata = MediaMetadata(
                title = originalName,
                fileName = originalName
            )
        )

        val updatedNote = note.copy(
            media = note.media + mediaItem,
            updatedAt = System.currentTimeMillis()
        )
        saveNote(updatedNote)
        updatedNote
    }

    /**
     * Legacy method alias maintained for backward compatibility.
     */
    suspend fun attachImageAndExtractTheme(note: Note, imageUri: Uri): Note {
        return attachImage(note, imageUri)
    }
}
