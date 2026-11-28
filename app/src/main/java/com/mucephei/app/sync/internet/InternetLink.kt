package com.mucephei.app.sync.internet

import android.content.Context
import android.os.Build
import android.util.Log
import com.mucephei.app.sync.P2pConnectionStatus
import com.mucephei.app.sync.P2pSyncEngine
import com.mucephei.app.sync.isLinked
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class LinkPhase { IDLE, PREPARING, WAITING_FOR_ANSWER, WAITING_FOR_HOST, CONNECTING, CONNECTED, FAILED }

data class InternetLinkState(
    val phase: LinkPhase = LinkPhase.IDLE,
    val isHost: Boolean = false,
    val code: String = "",
    /** Sealed invite to show as a QR code: the offer when hosting, the answer when joining. */
    val invite: String? = null,
    val message: String? = null,
    /** Technical details (error type, stack trace, CPU types) the person can copy and send for help. */
    val details: String? = null
)

/** One link for the whole app: it has to outlive the Sync dialog, because closing the dialog must not drop the room. */
object InternetLinkHolder {
    @Volatile private var instance: InternetLink? = null
    fun get(context: Context, engine: P2pSyncEngine): InternetLink =
        instance ?: synchronized(this) {
            instance ?: InternetLink(context.applicationContext, engine).also { instance = it }
        }
}

/**
 * Direct phone-to-phone sync over the internet with no server of ours and no VPN:
 *
 *  - Two phones behind home routers or mobile networks learn their public addresses from free public STUN servers
 *    and then send packets at each other at the same moment (hole punching), using a WebRTC data channel. That
 *    channel is encrypted with DTLS.
 *  - The phones introduce themselves by swapping two small "invites" (QR image, photo, or text) that are sealed
 *    with the room code ([InviteCodec]), so no signalling server is needed.
 *  - The existing sync engine runs unchanged on top, through a loopback socket bridge, so everything it sends is
 *    still AES-GCM encrypted with a key made from the same room code (end to end, inside the DTLS channel).
 *
 * It is best effort: strict NATs (common on mobile data) can block direct connections, and there is no relay.
 */
class InternetLink(private val context: Context, private val engine: P2pSyncEngine) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(InternetLinkState())
    val state: StateFlow<InternetLinkState> = _state.asStateFlow()

    private val lock = Any()
    @Volatile private var session = 0
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var channel: DataChannel? = null
    private var bridge: Bridge? = null
    private var joinerListener: ServerSocket? = null
    private var timeoutJob: Job? = null
    private var gathering = CompletableDeferred<Unit>()

    init {
        // Follow the sync engine: it tells us when the two phones are really paired, or when that went wrong.
        scope.launch {
          try {
            engine.syncState.collect { s ->
                val phase = _state.value.phase
                when {
                    s.isLinked && phase in WAITING_PHASES -> {
                        timeoutJob?.cancel()
                        _state.update { it.copy(phase = LinkPhase.CONNECTED, message = null) }
                    }
                    s.status == P2pConnectionStatus.ERROR && phase in CONNECTING_PHASES ->
                        fail(s.errorMessage ?: "The other phone did not accept the connection. Check the room code.")
                    s.status == P2pConnectionStatus.DISCONNECTED && phase == LinkPhase.CONNECTED ->
                        fail("The other phone disconnected.")
                }
            }
          } catch (e: CancellationException) {
            throw e
          } catch (t: Throwable) {
            Log.e(TAG, "Sync state watcher stopped", t)
          }
        }
    }

    // ───────────────────────────── Host ─────────────────────────────

    /** Opens a room and prepares the first invite. The code is in [state] once this returns. */
    suspend fun startRoom(): Result<Unit> = withContext(Dispatchers.Default) {
        val my = beginAttempt()
        val code = newCode()
        _state.value = InternetLinkState(LinkPhase.PREPARING, isHost = true, code = code)
        try {
            // The room listens on this phone only; the data channel is the only way in.
            engine.startHostingRoom(customRoomCode = code, remoteAddress = LOOPBACK)
            val connection = newConnection(my)
            val dc = connection.createDataChannel("mucephei-sync", DataChannel.Init())
                ?: throw IllegalStateException("Could not open the data channel")
            synchronized(lock) { channel = dc }
            watchChannel(dc, my)
            val offer = connection.createOfferAwait()
            connection.setLocalAwait(offer)
            awaitGathering()
            val sdp = slim(connection.localDescription.description)
            val sealed = InviteCodec.seal(InviteCodec.Kind.OFFER, sdp, code)
            if (my != session) return@withContext Result.failure(CancellationException())
            _state.update { it.copy(phase = LinkPhase.WAITING_FOR_ANSWER, invite = sealed) }
            armTimeout(my, WAIT_FOR_PEER_MS, "Nobody joined in time, so the invite has probably expired. Start a new room.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failIfCurrent(my, friendly("Could not prepare the room", e), e)
            Result.failure(e)
        }
    }

    /** Host: the other person's answer arrived (scanned, picked or pasted). */
    suspend fun applyAnswer(text: String): Result<Unit> = withContext(Dispatchers.Default) {
        val st = _state.value
        if (!st.isHost || st.phase != LinkPhase.WAITING_FOR_ANSWER) {
            return@withContext Result.failure(IllegalStateException("There is no room waiting for an answer."))
        }
        val my = session
        try {
            val (kind, sdp) = InviteCodec.open(text, st.code)
            if (kind != InviteCodec.Kind.ANSWER) {
                throw InviteCodec.InviteException("That is an invitation, not an answer. Import the answer you were sent back.")
            }
            val connection = pc ?: throw IllegalStateException("The room is no longer open.")
            connection.setRemoteAwait(SessionDescription(SessionDescription.Type.ANSWER, sdp))
            _state.update { it.copy(phase = LinkPhase.CONNECTING, message = null) }
            armTimeout(my, CONNECT_MS, FAILED_TO_CONNECT)
            Result.success(Unit)
        } catch (e: InviteCodec.InviteException) {
            Result.failure(e) // the person can try again; the room stays open
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failIfCurrent(my, friendly("Could not use that answer", e), e)
            Result.failure(e)
        }
    }

    // ───────────────────────────── Joiner ─────────────────────────────

    /** Joins a room from the host's invite and the room code. The answer to send back is in [state] once done. */
    suspend fun joinRoom(code: String, inviteText: String): Result<Unit> = withContext(Dispatchers.Default) {
        // Check the invite first so a typo does not tear anything down.
        val (kind, sdp) = try {
            InviteCodec.open(inviteText, code)
        } catch (e: InviteCodec.InviteException) {
            return@withContext Result.failure(e)
        }
        if (kind != InviteCodec.Kind.OFFER) {
            return@withContext Result.failure(
                InviteCodec.InviteException("That is an answer, not an invitation. Import the invitation the host sent you.")
            )
        }
        val my = beginAttempt()
        _state.value = InternetLinkState(LinkPhase.PREPARING, isHost = false, code = code)
        try {
            val listener = ServerSocket(0, 1, InetAddress.getByName(LOOPBACK))
            synchronized(lock) { joinerListener = listener }
            val connection = newConnection(my)
            connection.setRemoteAwait(SessionDescription(SessionDescription.Type.OFFER, sdp))
            val answer = connection.createAnswerAwait()
            connection.setLocalAwait(answer)
            awaitGathering()
            val sealed = InviteCodec.seal(InviteCodec.Kind.ANSWER, slim(connection.localDescription.description), code)
            if (my != session) return@withContext Result.failure(CancellationException())
            _state.update { it.copy(phase = LinkPhase.WAITING_FOR_HOST, invite = sealed) }
            armTimeout(my, WAIT_FOR_PEER_MS, "The host did not connect in time, so your answer has probably expired. Start again.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failIfCurrent(my, friendly("Could not join", e), e)
            Result.failure(e)
        }
    }

    // ───────────────────────────── Ending ─────────────────────────────

    /** Cancel or disconnect: closes the link and the sync session. */
    fun close() {
        synchronized(lock) { session++ }
        teardown()
        _state.value = InternetLinkState()
        runCatching { engine.disconnect() }
    }

    /** Clears a failed attempt so the person can start again. */
    fun reset() {
        synchronized(lock) { session++ }
        teardown()
        _state.value = InternetLinkState()
    }

    private fun fail(message: String, cause: Throwable? = null) {
        if (cause != null) Log.e(TAG, message, cause)
        synchronized(lock) { session++ }
        teardown()
        _state.value = InternetLinkState(phase = LinkPhase.FAILED, message = message, details = cause?.let { describe(it) })
        runCatching { engine.disconnect() }
    }

    private fun failIfCurrent(my: Int, message: String, cause: Throwable? = null) {
        if (my == session) fail(message, cause)
    }

    /** Turns anything thrown (including Errors such as UnsatisfiedLinkError) into a message for the person. */
    private fun friendly(prefix: String, t: Throwable): String = when (t) {
        is UnsatisfiedLinkError, is NoClassDefFoundError, is ExceptionInInitializerError ->
            "$prefix: the WebRTC library could not be loaded on this device (CPU: ${Build.SUPPORTED_ABIS.joinToString()}). " +
                "Tap Copy details and send it to the developer."
        else -> "$prefix: ${t.localizedMessage ?: t.javaClass.simpleName}"
    }

    private fun describe(t: Throwable): String = buildString {
        append("MuCephei internet link\n")
        append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n")
        append("CPU: ${Build.SUPPORTED_ABIS.joinToString()}\n\n")
        append(Log.getStackTraceString(t).lines().take(25).joinToString("\n"))
    }

    /** Callbacks run on WebRTC's own threads: an exception thrown there would crash the whole app. */
    private inline fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log.e(TAG, "Error in $what", t)
            fail(friendly("The connection failed", t), t)
        }
    }

    private fun beginAttempt(): Int {
        synchronized(lock) { session++ }
        teardown()
        return session
    }

    private fun armTimeout(my: Int, afterMs: Long, message: String) {
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(afterMs)
            if (my == session && _state.value.phase in WAITING_PHASES) fail(message)
        }
    }

    /** Releases WebRTC objects on their own thread: disposing from inside a WebRTC callback can deadlock. */
    private fun teardown() {
        val b: Bridge?
        val dc: DataChannel?
        val c: PeerConnection?
        val f: PeerConnectionFactory?
        val l: ServerSocket?
        synchronized(lock) {
            timeoutJob?.cancel()
            timeoutJob = null
            b = bridge; dc = channel; c = pc; f = factory; l = joinerListener
            bridge = null; channel = null; pc = null; factory = null; joinerListener = null
        }
        if (b == null && dc == null && c == null && f == null && l == null) return
        thread(name = "inet-teardown", isDaemon = true) {
            runCatching { b?.close() }
            runCatching { l?.close() }
            runCatching { dc?.close() }
            runCatching { dc?.dispose() }
            runCatching { c?.close() }
            runCatching { c?.dispose() }
            runCatching { f?.dispose() }
        }
    }

    // ───────────────────────────── WebRTC plumbing ─────────────────────────────

    private fun newConnection(my: Int): PeerConnection {
        ensureInitialized(context)
        val f = PeerConnectionFactory.builder().createPeerConnectionFactory()
        gathering = CompletableDeferred()
        val config = PeerConnection.RTCConfiguration(
            STUN_SERVERS.map { PeerConnection.IceServer.builder(it).createIceServer() }
        ).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
        }
        val connection = f.createPeerConnection(config, connectionObserver(my))
            ?: throw IllegalStateException("Could not start the connection")
        synchronized(lock) {
            factory = f
            pc = connection
        }
        return connection
    }

    private fun connectionObserver(my: Int) = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) = guarded("onIceConnectionChange") {
            if (my == session && state == PeerConnection.IceConnectionState.FAILED && _state.value.phase in CONNECTING_PHASES) {
                fail(FAILED_TO_CONNECT)
            }
        }
        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) = guarded("onConnectionChange") {
            if (my == session && newState == PeerConnection.PeerConnectionState.FAILED && _state.value.phase in CONNECTING_PHASES) {
                fail(FAILED_TO_CONNECT)
            }
        }
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = guarded("onIceGatheringChange") {
            if (state == PeerConnection.IceGatheringState.COMPLETE) gathering.complete(Unit)
        }
        override fun onIceCandidate(candidate: IceCandidate?) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
        override fun onAddStream(stream: MediaStream?) {}
        override fun onRemoveStream(stream: MediaStream?) {}
        override fun onDataChannel(dc: DataChannel?) = guarded("onDataChannel") {
            if (dc != null && my == session) {
                synchronized(lock) { channel = dc }
                watchChannel(dc, my)
            }
        }
        override fun onRenegotiationNeeded() {}
    }

    private fun watchChannel(dc: DataChannel, my: Int) {
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() = guarded("onStateChange") {
                if (my == session) {
                    when (dc.state()) {
                        DataChannel.State.OPEN -> onChannelOpen(dc, my)
                        DataChannel.State.CLOSED ->
                            if (_state.value.phase in CONNECTING_PHASES) fail("The connection to the other phone was closed.")
                        else -> {}
                    }
                }
            }
            override fun onMessage(buffer: DataChannel.Buffer?) = guarded("onMessage") {
                if (buffer != null) bridge?.onRemoteData(buffer)
            }
        })
    }

    private fun onChannelOpen(dc: DataChannel, my: Int) {
        val st = _state.value
        val b = Bridge(dc)
        synchronized(lock) { bridge = b }
        if (st.isHost) {
            // Hand the channel to the room this phone is hosting (it listens on loopback only).
            try {
                val socket = Socket()
                socket.connect(InetSocketAddress(LOOPBACK, engine.syncState.value.hostPort), 5_000)
                b.attach(socket)
            } catch (e: Exception) {
                failIfCurrent(my, "Could not reach the local room: ${e.localizedMessage ?: "unknown error"}")
            }
        } else {
            // Joining: the sync engine connects to a loopback port and the bridge forwards it through the channel.
            _state.update { it.copy(phase = LinkPhase.CONNECTING, message = null) }
            armTimeout(my, CONNECT_MS, FAILED_TO_CONNECT)
            val listener = joinerListener
            if (listener == null) {
                failIfCurrent(my, "The connection was not ready. Start again.")
                return
            }
            thread(name = "inet-join-accept", isDaemon = true) {
                try {
                    listener.soTimeout = 15_000
                    b.attach(listener.accept())
                } catch (e: Exception) {
                    failIfCurrent(my, "Could not start syncing: ${e.localizedMessage ?: "unknown error"}")
                }
            }
            engine.joinRoom(hostIp = LOOPBACK, port = listener.localPort, roomCode = st.code)
        }
    }

    /** Copies bytes both ways between the sync engine's local socket and the data channel. */
    private inner class Bridge(private val dc: DataChannel) {
        private val incoming = LinkedBlockingQueue<ByteArray>()
        @Volatile private var socket: Socket? = null
        @Volatile private var closed = false

        fun attach(s: Socket) {
            socket = s
            runCatching { s.tcpNoDelay = true }
            thread(name = "inet-bridge-out", isDaemon = true) { // channel -> engine
                try {
                    val out = s.getOutputStream()
                    while (!closed) {
                        val chunk = incoming.take()
                        if (chunk.isEmpty()) break
                        out.write(chunk)
                        out.flush()
                    }
                } catch (_: Throwable) {
                } finally {
                    ended()
                }
            }
            thread(name = "inet-bridge-in", isDaemon = true) { // engine -> channel
                try {
                    val input = s.getInputStream()
                    val buf = ByteArray(CHUNK_BYTES)
                    while (!closed) {
                        val n = input.read(buf)
                        if (n < 0) break
                        var waited = 0
                        while (!closed && dc.bufferedAmount() > HIGH_WATER_BYTES && waited < 30_000) {
                            Thread.sleep(10)
                            waited += 10
                        }
                        if (!dc.send(DataChannel.Buffer(ByteBuffer.wrap(buf.copyOf(n)), true))) break
                    }
                } catch (_: Throwable) {
                } finally {
                    ended()
                }
            }
        }

        fun onRemoteData(buffer: DataChannel.Buffer) {
            val bytes = ByteArray(buffer.data.remaining())
            buffer.data.get(bytes)
            incoming.add(bytes)
        }

        fun close() {
            closed = true
            incoming.add(ByteArray(0))
            runCatching { socket?.close() }
        }

        private fun ended() {
            if (!closed && _state.value.phase in CONNECTING_PHASES) fail("The connection to the other phone ended.")
        }
    }

    // ───────────────────────────── helpers ─────────────────────────────

    private suspend fun awaitGathering() {
        // Public STUN servers can be slow or unreachable; go on with whatever addresses were found after a while.
        withTimeoutOrNull(GATHER_TIMEOUT_MS) { gathering.await() }
    }

    private suspend fun PeerConnection.createOfferAwait(): SessionDescription = suspendCancellableCoroutine { c ->
        createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp != null) c.resume(sdp) else c.resumeWithException(IllegalStateException("No offer was created"))
            }
            override fun onCreateFailure(error: String?) = c.resumeWithException(IllegalStateException(error ?: "createOffer failed"))
            override fun onSetSuccess() {}
            override fun onSetFailure(error: String?) {}
        }, MediaConstraints())
    }

    private suspend fun PeerConnection.createAnswerAwait(): SessionDescription = suspendCancellableCoroutine { c ->
        createAnswer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp != null) c.resume(sdp) else c.resumeWithException(IllegalStateException("No answer was created"))
            }
            override fun onCreateFailure(error: String?) = c.resumeWithException(IllegalStateException(error ?: "createAnswer failed"))
            override fun onSetSuccess() {}
            override fun onSetFailure(error: String?) {}
        }, MediaConstraints())
    }

    private suspend fun PeerConnection.setLocalAwait(sdp: SessionDescription): Unit = suspendCancellableCoroutine { c ->
        setLocalDescription(object : SdpObserver {
            override fun onSetSuccess() = c.resume(Unit)
            override fun onSetFailure(error: String?) = c.resumeWithException(IllegalStateException(error ?: "setLocalDescription failed"))
            override fun onCreateSuccess(sdp: SessionDescription?) {}
            override fun onCreateFailure(error: String?) {}
        }, sdp)
    }

    private suspend fun PeerConnection.setRemoteAwait(sdp: SessionDescription): Unit = suspendCancellableCoroutine { c ->
        setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() = c.resume(Unit)
            override fun onSetFailure(error: String?) = c.resumeWithException(IllegalStateException(error ?: "setRemoteDescription failed"))
            override fun onCreateSuccess(sdp: SessionDescription?) {}
            override fun onCreateFailure(error: String?) {}
        }, sdp)
    }

    /**
     * Keeps only the addresses that can help (UDP, no link-local) so the invite stays small enough for a clear QR code.
     */
    private fun slim(sdp: String): String {
        val kept = sdp.split("\r\n", "\n").filter { it.isNotBlank() }.filter { line ->
            if (!line.startsWith("a=candidate:")) return@filter true
            val p = line.removePrefix("a=candidate:").split(" ")
            p.size > 5 && p[2].equals("udp", ignoreCase = true) && !p[4].startsWith("fe80", ignoreCase = true)
        }
        return kept.joinToString("\r\n") + "\r\n"
    }

    private fun newCode(): String = (10_000_000 + SecureRandom().nextInt(90_000_000)).toString()

    companion object {
        const val CODE_LENGTH = 8
        private const val TAG = "InternetLink"
        private const val LOOPBACK = "127.0.0.1"
        private const val CHUNK_BYTES = 16 * 1024
        private const val HIGH_WATER_BYTES = 1_000_000L
        private const val GATHER_TIMEOUT_MS = 8_000L
        private const val CONNECT_MS = 30_000L
        private const val WAIT_FOR_PEER_MS = 10 * 60_000L
        private const val FAILED_TO_CONNECT =
            "Could not connect directly. Your network (or the other phone's) probably blocks it, which is common on mobile data. " +
                "Try Wi-Fi on both phones, or use the Remote (VPN) tab with a VPN such as Tailscale."

        private val STUN_SERVERS = listOf(
            "stun:stun.l.google.com:19302",
            "stun:stun1.l.google.com:19302",
            "stun:stun.cloudflare.com:3478"
        )
        private val WAITING_PHASES = setOf(LinkPhase.WAITING_FOR_ANSWER, LinkPhase.WAITING_FOR_HOST, LinkPhase.CONNECTING)
        private val CONNECTING_PHASES = setOf(LinkPhase.WAITING_FOR_HOST, LinkPhase.CONNECTING, LinkPhase.CONNECTED)

        private var initialized = false

        @Synchronized
        private fun ensureInitialized(context: Context) {
            if (initialized) return
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions()
            )
            initialized = true
        }
    }
}
