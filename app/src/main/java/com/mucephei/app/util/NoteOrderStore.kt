package com.mucephei.app.util

import android.content.Context
import com.mucephei.app.data.model.Note

/**
 * The manual order of notes in Capsule (set by drag and drop). Kept on this device only, so it
 * needs no database change and is never overwritten by P2P sync.
 *
 * Notes not in the list (new ones) appear first, newest first; the rest follow in manual order.
 */
class NoteOrderStore(context: Context) {
    private val prefs = context.getSharedPreferences("note_manual_order", Context.MODE_PRIVATE)

    fun load(): List<String> =
        prefs.getString("order", "")?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

    fun save(order: List<String>) {
        prefs.edit().putString("order", order.distinct().joinToString(",")).apply()
    }
}

/** Applies [order] to a DB-sorted list: new notes first, then manual order; pinned notes stay on top. */
fun List<Note>.applyManualOrder(order: List<String>): List<Note> {
    if (order.isEmpty()) return this
    val position = HashMap<String, Int>(order.size)
    order.forEachIndexed { i, id -> position[id] = i }
    val fresh = filter { position[it.id] == null }
    val known = filter { position[it.id] != null }.sortedBy { position[it.id] }
    val all = fresh + known
    return all.filter { it.isPinned } + all.filter { !it.isPinned }
}
