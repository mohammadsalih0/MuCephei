package com.mucephei.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.sync.SketchMsg

/**
 * Connects a [SketchState] to a P2P session: what you draw is sent as you draw it, what the other person
 * draws appears on your page, and undo, clear and paper changes are shared. [session] names the drawing
 * (the note's id, or "live" for the free canvas) so two different pages never mix.
 * Opening the page also asks the partner for what is already on theirs.
 */
@Composable
fun rememberSketchSync(p2pEngine: P2pSyncEngine, session: String, state: SketchState): SketchHooks {
    fun freehand(t: SketchTool) = t == SketchTool.PEN || t == SketchTool.HIGHLIGHTER || t == SketchTool.ERASER

    DisposableEffect(p2pEngine, session, state) {
        val listener: (SketchMsg) -> Unit = { m ->
            if (m.session == session) {
                if (m.op == "hello") {
                    // The partner just opened the page: send them everything that is on ours.
                    if (state.paper != SketchPaper.CLEAR) p2pEngine.sendSketch(SketchMsg(session, "paper", paper = state.paper.name))
                    state.strokes.toList().forEach { p2pEngine.sendSketch(it.toMessage(session, state.size, "stroke")) }
                } else {
                    state.applyRemote(m)
                }
            }
        }
        p2pEngine.onSketchMessage = listener
        p2pEngine.sendSketch(SketchMsg(session, "hello"))
        onDispose { if (p2pEngine.onSketchMessage === listener) p2pEngine.onSketchMessage = null }
    }

    return remember(p2pEngine, session, state) {
        SketchHooks(
            onStroke = { s -> p2pEngine.sendSketch(s.toMessage(session, state.size, "stroke")) },
            onLive = { s, from ->
                if (!freehand(s.tool) || from == 0) p2pEngine.sendSketch(s.toMessage(session, state.size, "live_start"))
                else p2pEngine.sendSketch(s.toMessage(session, state.size, "live_add", from))
            },
            onUndo = { p2pEngine.sendSketch(SketchMsg(session, "undo")) },
            onClear = { p2pEngine.sendSketch(SketchMsg(session, "clear")) },
            onPaper = { p -> p2pEngine.sendSketch(SketchMsg(session, "paper", paper = p.name)) }
        )
    }
}
