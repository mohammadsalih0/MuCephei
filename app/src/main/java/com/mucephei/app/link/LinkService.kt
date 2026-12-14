package com.mucephei.app.link

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.SystemClock
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mucephei.app.MuCepheiApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * The streaming door: a bound service speaking over a [Messenger]. It serves ONE operation, `ai.ask`, and answers in
 * pieces so the other app can show text as it is written. Same rules as the provider (the call goes through
 * [LinkRouter.askStreaming], which runs the same checks): who is calling comes from Android (`Message.sendingUid`),
 * never from the request text, and the caller must be linked with the `ai:ask` scope.
 *
 * Messages (see [LinkConstants]): the client sends MSG_ASK (Bundle "request" = request JSON, `replyTo` = its Messenger)
 * and may send MSG_CANCEL; the service replies MSG_PARTIAL (Bundle "text" = the whole answer so far) any number of times,
 * then exactly one MSG_DONE (Bundle "response" = the final response JSON, success or error). A cancelled ask sends no DONE.
 */
class LinkService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Running asks, by "<uid>:<request id>". */
    private val jobs = ConcurrentHashMap<String, Job>()

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                LinkConstants.MSG_ASK -> ask(msg)
                LinkConstants.MSG_CANCEL -> jobs.remove(key(msg.sendingUid, msg.data?.getString("id")))?.cancel()
                else -> super.handleMessage(msg)
            }
        }
    }
    private val messenger = Messenger(handler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onUnbind(intent: Intent?): Boolean {
        // The client is gone: stop answering for it.
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun key(uid: Int, id: String?) = "$uid:${id.orEmpty()}"

    private fun ask(msg: Message) {
        val replyTo = msg.replyTo ?: return
        val uid = msg.sendingUid
        val request = msg.data?.getString("request").orEmpty()
        val id = runCatching { JsonParser.parseString(request).asJsonObject.get("id")?.asString?.take(64) }.getOrNull()
        val k = key(uid, id)
        if (jobs.containsKey(k)) { reply(replyTo, LinkConstants.MSG_DONE, "response", LinkRouter.err(id, "bad_request", "That request id is already running.").toString()); return }

        jobs[k] = scope.launch {
            val app = applicationContext as? MuCepheiApplication
            val response: JsonObject = try {
                // Same start-up rule as the provider: not before the launch-time restore and repair are finished.
                if (app == null || !app.linkReady.await(3, TimeUnit.SECONDS)) {
                    LinkRouter.err(id, "unavailable", "MuCephei is still starting. Try again in a moment.", "starting")
                } else {
                    var lastSent = 0L
                    LinkRouter.askStreaming(this@LinkService, LinkSecurity.packagesForUid(this@LinkService, uid), request) { text ->
                        // Throttled again here (the engine layer already limits it), and a gone client ends the work.
                        val now = SystemClock.uptimeMillis()
                        if (now - lastSent >= 120L) {
                            lastSent = now
                            if (!reply(replyTo, LinkConstants.MSG_PARTIAL, "text", text)) jobs.remove(k)?.cancel()
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                jobs.remove(k)
                throw e
            } catch (e: Throwable) {
                LinkRouter.err(id, "failed", "MuCephei could not complete that.")
            }
            jobs.remove(k)
            reply(replyTo, LinkConstants.MSG_DONE, "response", response.toString())
        }
    }

    /** Sends one message to the client. False if the client is gone. */
    private fun reply(to: Messenger, what: Int, field: String, value: String): Boolean = try {
        to.send(Message.obtain(null, what).apply { data = Bundle().apply { putString(field, value) } })
        true
    } catch (_: RemoteException) { false }
}
