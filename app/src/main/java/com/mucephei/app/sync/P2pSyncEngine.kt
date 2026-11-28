package com.mucephei.app.sync

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mucephei.app.data.db.NoteDao
import com.mucephei.app.data.db.NoteEntity
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.model.NoteDelta
import com.mucephei.app.data.model.RemoteCursorPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class P2pConnectionStatus { DISCONNECTED, PAIRING, CONNECTED_COOP_ROOM, SYNCING, ERROR }

data class P2pSyncState(
    val status: P2pConnectionStatus = P2pConnectionStatus.DISCONNECTED,
    val roomCode: String = "",
    val hostIp: String = "127.0.0.1",
    val hostPort: Int = 8888,
    val connectedPeerId: String? = null,
    val peerName: String? = null,
    val remoteCursor: RemoteCursorPosition? = null,
    val isServerHost: Boolean = false,
    val lastSyncTimestamp: Long = 0L,
    val errorMessage: String? = null,
    val notesSent: Int = 0,
    val notesReceived: Int = 0,
    val filesPending: Int = 0
)

/** True while two devices are paired (also during the first full sync). */
val P2pSyncState.isLinked: Boolean
    get() = status == P2pConnectionStatus.CONNECTED_COOP_ROOM || status == P2pConnectionStatus.SYNCING

/**
 * One message of the live sketch protocol. Coordinates are fractions (0..1) of the page and the width is a
 * fraction of the page width, so two phones with different screens see the same drawing.
 * [op]: "stroke", "undo", "clear", "paper".
 */
data class SketchMsg(
    val session: String,
    val op: String,
    val tool: String = "",
    val color: Int = 0,
    val width: Float = 0f,
    val pts: List<Float> = emptyList(),
    val paper: String = ""
)

/** AES-GCM with a key stretched from the shared room code: only someone who knows the code can talk to the room. */
internal class P2pCrypto(code: String) {
    private val key: SecretKeySpec
    private val random = SecureRandom()

    init {
        val salt = "mucephei-p2p-v1".toByteArray()
        val spec = PBEKeySpec(code.trim().toCharArray(), salt, 12_000, 256)
        val bytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } catch (e: Exception) {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        }
        key = SecretKeySpec(bytes, "AES")
    }

    fun encrypt(plain: String): String {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        return Base64.encodeToString(iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), FLAGS)
    }

    fun decryptOrNull(line: String): String? = try {
        val raw = Base64.decode(line, FLAGS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        String(cipher.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }

    companion object {
        const val FLAGS = Base64.NO_WRAP or Base64.URL_SAFE
    }
}

private class Session(val socket: Socket, val crypto: P2pCrypto) {
    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8), 64 * 1024)
    val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8), 64 * 1024)
    @Volatile var authed = false
}

/**
 * Local-first P2P sync between two phones on the same network (or a VPN tunnel).
 *
 *  - Pairing: a room code. Everything on the wire is AES-GCM encrypted with a key derived from it, and a
 *    wrong code never gets past the first message. The host keeps listening after a failed attempt.
 *  - What syncs: Capsule notes that are NOT private, including their stickers/reactions, folders, pins and
 *    deletions. Private notes are never sent, and a private note on this phone is never overwritten.
 *  - How: the database is watched, so every change to a shared note is sent, wherever in the app it was made.
 *    Attached files are offered first and only the missing ones are sent, in small chunks.
 *  - Live sketching: small normalised messages (see [SketchMsg]).
 */
class P2pSyncEngine(
    private val noteDao: NoteDao,
    private val mediaDirectory: File,
    private val deviceId: String = UUID.randomUUID().toString(),
    private val context: Context? = null
) {
    private val gson = Gson()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val main = Handler(Looper.getMainLooper())

    private val _syncState = MutableStateFlow(P2pSyncState())
    val syncState: StateFlow<P2pSyncState> = _syncState.asStateFlow()

    private val discovery: P2pDiscovery? = context?.let { P2pDiscovery(it) }
    val discoveredHosts: StateFlow<List<DiscoveredHost>> =
        discovery?.hosts ?: MutableStateFlow<List<DiscoveredHost>>(emptyList())

    @Volatile private var session: Session? = null
    private var serverSocket: ServerSocket? = null
    private var sessionJob: Job? = null

    /** note id -> "version:updatedAt" of the copy both sides last agreed on; stops sync echoes and repeats. */
    private val known = ConcurrentHashMap<String, String>()
    private val offeredFiles = ConcurrentHashMap<String, File>()
    private val incomingFiles = ConcurrentHashMap<String, Long>()

    /** Receives live sketch messages (on the main thread). One listener at a time: the open sketch screen. */
    var onSketchMessage: ((SketchMsg) -> Unit)? = null

    companion object {
        private const val CHUNK = 24 * 1024
        private const val MAX_FILE = 200L * 1024 * 1024
        private const val BATCH = 12
    }

    init {
        // Whatever changes in a shared note, from any screen, is sent: reactions, checklist ticks, folders...
        scope.launch {
            noteDao.getAllNotesIncludingDeleted().conflate().collect { entities ->
                if (!_syncState.value.isLinked || session?.authed != true) return@collect
                entities.map { it.toNote() }
                    .filter { !it.isPrivate && known[it.id] != fingerprint(it) }
                    .forEach { note ->
                        known[note.id] = fingerprint(note)
                        sendNote(note)
                    }
            }
        }
    }

    private fun fingerprint(n: Note) = "${n.version}:${n.updatedAt}"

    // ── Addresses and names ───────────────────────────────────────────────────────────────

    fun deviceName(): String = context?.let { discovery?.deviceName(it) } ?: android.os.Build.MODEL

    /** The Wi-Fi / hotspot address, preferring real LAN interfaces over mobile data and tunnels. */
    fun getLocalIpAddress(): String {
        try {
            val candidates = ArrayList<Pair<Int, String>>()
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val name = intf.name.lowercase()
                val rank = when {
                    name.startsWith("wlan") || name.startsWith("swlan") || name.startsWith("ap") -> 0
                    name.startsWith("eth") -> 1
                    name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("ppp") -> 9
                    name.startsWith("tun") || name.startsWith("tap") -> 5
                    else -> 3
                }
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) addr.hostAddress?.let { candidates.add(rank to it) }
                }
            }
            candidates.minByOrNull { it.first }?.let { return it.second }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return "127.0.0.1"
    }

    /**
     * The address of a VPN tunnel that is really up on this phone (OpenVPN, WireGuard, Tailscale...), or null.
     * It is read from the network interfaces, so it works with any VPN app, not only a profile imported here.
     */
    fun getTunnelIpAddress(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val name = intf.name.lowercase()
                if (!(name.startsWith("tun") || name.startsWith("tap") || name.startsWith("wg") || name.startsWith("utun"))) continue
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) addr.hostAddress?.let { return it }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    fun startDiscovery() = discovery?.startDiscovery()
    fun stopDiscovery() = discovery?.stopDiscovery()

    // ── Hosting and joining ───────────────────────────────────────────────────────────────

    /**
     * Hosts a room and returns its 6-digit code. Joiners on the same network see this device by name.
     *
     * With [remoteAddress] (this phone's VPN tunnel address) the room is for the Remote tab instead: it listens only
     * on that address, so it can be reached through the tunnel and not on the local Wi-Fi, it is not announced to
     * nearby devices, and the joiner is told to connect to that address.
     */
    fun startHostingRoom(port: Int = 8888, customRoomCode: String? = null, remoteAddress: String? = null): String {
        disconnect()
        val roomCode = customRoomCode?.trim()?.takeIf { it.isNotEmpty() } ?: (100000..999999).random().toString()
        val crypto = P2pCrypto(roomCode)
        _syncState.value = P2pSyncState(
            status = P2pConnectionStatus.PAIRING,
            roomCode = roomCode,
            hostIp = remoteAddress ?: getLocalIpAddress(),
            hostPort = port,
            isServerHost = true
        )
        sessionJob = scope.launch {
            try {
                val ss = openServerSocket(port, remoteAddress)
                serverSocket = ss
                _syncState.update { it.copy(hostPort = ss.localPort) }
                if (remoteAddress == null) discovery?.advertise(deviceName(), ss.localPort)
                var failures = 0
                while (isActive && failures < 12) {
                    val socket = try { ss.accept() } catch (e: Exception) { break }
                    if (acceptPeer(socket, crypto)) break else failures++
                }
                if (failures >= 12 && _syncState.value.status == P2pConnectionStatus.PAIRING) {
                    fail("Too many wrong codes. Start the room again.")
                }
            } catch (e: Exception) {
                if (_syncState.value.status != P2pConnectionStatus.DISCONNECTED) fail("Could not start the room: ${e.localizedMessage}")
            }
        }
        return roomCode
    }

    private fun openServerSocket(port: Int, bindAddress: String? = null): ServerSocket {
        var last: Exception? = null
        val bindTo = bindAddress?.let { java.net.InetAddress.getByName(it) }
        for (p in port..port + 10) {
            try { return if (bindTo != null) ServerSocket(p, 50, bindTo) else ServerSocket(p) } catch (e: Exception) { last = e }
        }
        throw last ?: IllegalStateException("No free port")
    }

    /** Waits for the first message; a peer that cannot encrypt it with the room code is turned away. */
    private fun acceptPeer(socket: Socket, crypto: P2pCrypto): Boolean {
        val s = try {
            socket.soTimeout = 8000
            Session(socket, crypto)
        } catch (e: Exception) {
            return false
        }
        try {
            val first = s.reader.readLine() ?: return false.also { socket.close() }
            val json = crypto.decryptOrNull(first)
            val msg = json?.let { parseEnvelope(it) }
            if (msg == null || msg.first != "PAIR_REQUEST") {
                writePlain(s, "PAIR_REJECT", mapOf("reason" to "Wrong room code"))
                socket.close()
                return false
            }
            val info = gson.fromJson(msg.second, Map::class.java) as? Map<*, *>
            session = s
            s.authed = true
            socket.soTimeout = 0
            send("PAIR_ACCEPT", mapOf("deviceId" to deviceId, "name" to deviceName()))
            onPaired(info?.get("deviceId") as? String, info?.get("name") as? String)
            readLoop(s)
            return true
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            return false
        }
    }

    /** Joins a host. Everything after the first message is encrypted with a key made from [roomCode]. */
    fun joinRoom(hostIp: String, port: Int = 8888, roomCode: String) {
        disconnect()
        _syncState.value = P2pSyncState(
            status = P2pConnectionStatus.PAIRING,
            roomCode = roomCode.trim(),
            hostIp = hostIp.trim(),
            hostPort = port,
            isServerHost = false
        )
        sessionJob = scope.launch {
            try {
                val crypto = P2pCrypto(roomCode)
                val socket = Socket()
                socket.connect(InetSocketAddress(hostIp.trim(), port), 6000)
                socket.soTimeout = 8000
                val s = Session(socket, crypto)
                session = s
                send("PAIR_REQUEST", mapOf("deviceId" to deviceId, "name" to deviceName()), allowUnauthed = true)

                val reply = s.reader.readLine() ?: throw IllegalStateException("The other device closed the connection")
                val decrypted = crypto.decryptOrNull(reply)
                if (decrypted == null) {
                    fail("Wrong room code.")
                    return@launch
                }
                val parsed = parseEnvelope(decrypted)
                if (parsed?.first != "PAIR_ACCEPT") {
                    fail("The room did not accept the connection.")
                    return@launch
                }
                val info = gson.fromJson(parsed.second, Map::class.java) as? Map<*, *>
                s.authed = true
                socket.soTimeout = 0
                onPaired(info?.get("deviceId") as? String, info?.get("name") as? String)
                readLoop(s)
            } catch (e: Exception) {
                if (_syncState.value.status != P2pConnectionStatus.DISCONNECTED) {
                    fail("Could not connect: ${e.localizedMessage ?: "unreachable address"}")
                }
            }
        }
    }

    private fun onPaired(peerId: String?, peerName: String?) {
        discovery?.stopAdvertising()
        _syncState.update {
            it.copy(status = P2pConnectionStatus.SYNCING, connectedPeerId = peerId, peerName = peerName, errorMessage = null)
        }
        scope.launch { syncAll() }
    }

    /** Sends every shared note again (used right after pairing, and by "Sync now"). */
    fun syncNow() {
        if (!_syncState.value.isLinked) return
        scope.launch {
            known.clear()
            syncAll()
        }
    }

    private suspend fun syncAll() {
        _syncState.update { it.copy(status = P2pConnectionStatus.SYNCING) }
        val shared = noteDao.getNotesModifiedSince(0L).map { it.toNote() }.filter { !it.isPrivate }
        shared.chunked(BATCH).forEach { batch ->
            batch.forEach { known[it.id] = fingerprint(it) }
            offerFiles(batch)
            send("SYNC_BATCH", batch)
        }
        _syncState.update { it.copy(notesSent = it.notesSent + shared.size) }
        send("SYNC_DONE", mapOf("count" to shared.size))
        _syncState.update { it.copy(status = P2pConnectionStatus.CONNECTED_COOP_ROOM) }
    }

    // ── Sending ───────────────────────────────────────────────────────────────────────────

    private fun offerFiles(notes: List<Note>) {
        val files = notes.flatMap { it.media }
            .mapNotNull { File(it.uri).takeIf { f -> f.isFile && f.length() in 1..MAX_FILE } }
            .distinctBy { it.name }
        if (files.isEmpty()) return
        files.forEach { offeredFiles[it.name] = it }
        send("MEDIA_OFFER", files.map { mapOf("n" to it.name, "s" to it.length()) })
    }

    private fun sendNote(note: Note) {
        offerFiles(listOf(note))
        send("DELTA", NoteDelta(noteId = note.id, updatedNote = note, senderDeviceId = deviceId))
        _syncState.update { it.copy(notesSent = it.notesSent + 1) }
    }

    /** Kept so existing callers still work: the database watcher already sends every change. */
    fun broadcastNoteDelta(updatedNote: Note) {
        if (!_syncState.value.isLinked || updatedNote.isPrivate) return
        if (known[updatedNote.id] == fingerprint(updatedNote)) return
        known[updatedNote.id] = fingerprint(updatedNote)
        scope.launch { sendNote(updatedNote) }
    }

    fun broadcastCursorPosition(noteId: String, x: Float, y: Float, isDrawing: Boolean) {
        if (!_syncState.value.isLinked) return
        send("CURSOR", RemoteCursorPosition(peerId = deviceId, noteId = noteId, x = x, y = y, isDrawing = isDrawing))
    }

    fun sendSketch(msg: SketchMsg) {
        if (!_syncState.value.isLinked) return
        send("SKETCH", msg)
    }

    private fun sendFile(file: File) {
        try {
            val total = ((file.length() + CHUNK - 1) / CHUNK).toInt().coerceAtLeast(1)
            FileInputStream(file).use { input ->
                val buffer = ByteArray(CHUNK)
                var index = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    val data = Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP)
                    send("MEDIA_CHUNK", mapOf("n" to file.name, "i" to index, "c" to total, "d" to data))
                    index++
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun parseEnvelope(json: String): Pair<String, String>? = try {
        val map = gson.fromJson(json, Map::class.java) as? Map<*, *>
        val t = map?.get("t") as? String
        val p = map?.get("p") as? String
        if (t != null && p != null) t to p else null
    } catch (e: Exception) {
        null
    }

    private fun writePlain(s: Session, type: String, payload: Any) {
        try {
            val line = Base64.encodeToString(
                gson.toJson(mapOf("t" to type, "p" to gson.toJson(payload))).toByteArray(Charsets.UTF_8),
                P2pCrypto.FLAGS
            )
            synchronized(s) { s.writer.write(line); s.writer.write("\n"); s.writer.flush() }
        } catch (_: Exception) {}
    }

    private fun send(type: String, payload: Any, allowUnauthed: Boolean = false) {
        val s = session ?: return
        if (!s.authed && !allowUnauthed) return
        try {
            val line = s.crypto.encrypt(gson.toJson(mapOf("t" to type, "p" to gson.toJson(payload))))
            // One writer at a time: a chunk, a note and a pen stroke must never interleave on the wire.
            synchronized(s) {
                s.writer.write(line)
                s.writer.write("\n")
                s.writer.flush()
            }
        } catch (e: Exception) {
            if (_syncState.value.isLinked) fail("The connection was lost.")
        }
    }

    // ── Receiving ─────────────────────────────────────────────────────────────────────────

    private fun readLoop(s: Session) {
        try {
            while (true) {
                val line = s.reader.readLine() ?: break
                if (line.isBlank()) continue
                val json = s.crypto.decryptOrNull(line) ?: continue // not encrypted with our key: ignored
                val (type, payload) = parseEnvelope(json) ?: continue
                handle(type, payload)
            }
        } catch (e: Exception) {
            // Socket closed: handled below.
        }
        if (session === s && _syncState.value.status != P2pConnectionStatus.DISCONNECTED) {
            if (_syncState.value.isLinked) fail("The other device disconnected.") else disconnect()
        }
    }

    private fun handle(type: String, payload: String) {
        try {
            when (type) {
                "SYNC_BATCH" -> {
                    val notes: List<Note> = gson.fromJson(payload, object : TypeToken<List<Note>>() {}.type)
                    scope.launch { notes.forEach { applyRemote(it) } }
                }
                "DELTA" -> {
                    val delta = gson.fromJson(payload, NoteDelta::class.java)
                    if (delta.senderDeviceId != deviceId) scope.launch { applyRemote(delta.updatedNote) }
                }
                "SYNC_DONE" -> _syncState.update { it.copy(lastSyncTimestamp = System.currentTimeMillis()) }
                "MEDIA_OFFER" -> {
                    val offers: List<Map<String, Any>> = gson.fromJson(payload, object : TypeToken<List<Map<String, Any>>>() {}.type)
                    val wanted = ArrayList<String>()
                    offers.forEach { o ->
                        val name = File(o["n"] as? String ?: return@forEach).name
                        val size = (o["s"] as? Number)?.toLong() ?: return@forEach
                        val local = File(mediaDirectory, name)
                        if (!local.exists() || local.length() != size) {
                            wanted.add(name)
                            incomingFiles[name] = size
                        }
                    }
                    if (wanted.isNotEmpty()) {
                        _syncState.update { it.copy(filesPending = incomingFiles.size) }
                        send("MEDIA_WANT", wanted)
                    }
                }
                "MEDIA_WANT" -> {
                    val names: List<String> = gson.fromJson(payload, object : TypeToken<List<String>>() {}.type)
                    names.forEach { n -> offeredFiles[n]?.let { f -> scope.launch { sendFile(f) } } }
                }
                "MEDIA_CHUNK" -> receiveChunk(gson.fromJson(payload, Map::class.java))
                "CURSOR" -> {
                    val c = gson.fromJson(payload, RemoteCursorPosition::class.java)
                    if (c.peerId != deviceId) _syncState.update { it.copy(remoteCursor = c) }
                }
                "SKETCH" -> {
                    val m = gson.fromJson(payload, SketchMsg::class.java)
                    main.post { onSketchMessage?.invoke(m) }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun receiveChunk(map: Map<*, *>?) {
        map ?: return
        val name = File(map["n"] as? String ?: return).name
        val index = (map["i"] as? Number)?.toInt() ?: return
        val count = (map["c"] as? Number)?.toInt() ?: return
        val data = map["d"] as? String ?: return
        try {
            if (!mediaDirectory.exists()) mediaDirectory.mkdirs()
            val part = File(mediaDirectory, "$name.part")
            FileOutputStream(part, index != 0).use { it.write(Base64.decode(data, Base64.NO_WRAP)) }
            if (index == count - 1) {
                val target = File(mediaDirectory, name)
                if (target.exists()) target.delete()
                part.renameTo(target)
                incomingFiles.remove(name)
                _syncState.update { it.copy(filesPending = incomingFiles.size) }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** Stores a note from the other device, unless it is older, or this phone keeps that note private. */
    private suspend fun applyRemote(note: Note) {
        if (note.isPrivate) return
        val existing = noteDao.getNoteById(note.id)
        if (existing != null && existing.isPrivate) return
        val fixedMedia = note.media.map { it.copy(uri = File(mediaDirectory, File(it.uri).name).absolutePath) }
        val fixed = note.copy(media = fixedMedia)
        // Remember it before writing, so the database watcher does not send it straight back.
        known[fixed.id] = fingerprint(fixed)
        if (noteDao.reconcileLwwDelta(NoteEntity.fromNote(fixed))) {
            _syncState.update { it.copy(notesReceived = it.notesReceived + 1, lastSyncTimestamp = System.currentTimeMillis()) }
        }
    }

    // ── Ending ────────────────────────────────────────────────────────────────────────────

    private fun fail(message: String) {
        closeEverything()
        _syncState.value = P2pSyncState(status = P2pConnectionStatus.ERROR, errorMessage = message)
    }

    fun disconnect() {
        closeEverything()
        _syncState.value = P2pSyncState(status = P2pConnectionStatus.DISCONNECTED)
    }

    private fun closeEverything() {
        discovery?.stopAdvertising()
        val s = session
        session = null
        sessionJob?.cancel()
        sessionJob = null
        try { s?.socket?.close() } catch (_: Exception) {}
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        known.clear()
        offeredFiles.clear()
        incomingFiles.clear()
    }
}
