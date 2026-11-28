package com.mucephei.app.sync.backup

import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptography for backups.
 *
 *  - The archive itself (optional): a streaming AES-256-GCM container. Memory stays flat however large the media
 *    is, every 64 KB chunk is authenticated, and the last chunk is marked so a truncated file is detected.
 *  - The API-key vault (optional, independent of the above): a small separate blob that opens with a
 *    six-character password. A wrong password only loses the keys; everything else restores normally.
 */
internal object BackupCrypto {
    const val MAGIC = "MCB2"
    private const val CHUNK = 64 * 1024
    private val random = SecureRandom()

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val bytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } catch (e: Exception) {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        }
        return SecretKeySpec(bytes, "AES")
    }

    fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    private fun chunkIv(base: ByteArray, counter: Int): ByteArray {
        val iv = base.copyOf()
        val c = ByteBuffer.allocate(4).putInt(counter).array()
        for (i in 0 until 4) iv[8 + i] = (iv[8 + i].toInt() xor c[i].toInt()).toByte()
        return iv
    }

    // ── Streaming container ───────────────────────────────────────────────────────────

    /** Writes the header and returns a stream that encrypts everything written to it. */
    fun encryptingStream(out: OutputStream, password: CharArray, iterations: Int = 120_000): OutputStream {
        val salt = randomBytes(16)
        val baseIv = randomBytes(12)
        out.write(MAGIC.toByteArray(Charsets.US_ASCII))
        out.write(1)
        out.write(salt)
        out.write(baseIv)
        out.write(ByteBuffer.allocate(4).putInt(iterations).array())
        return GcmChunkOut(out, deriveKey(password, salt, iterations), baseIv)
    }

    /** Reads the header already positioned after the magic; returns a stream of the decrypted bytes. */
    fun decryptingStream(input: InputStream, password: CharArray): InputStream {
        val version = input.read()
        if (version != 1) throw IllegalArgumentException("Unsupported backup container v$version")
        val salt = ByteArray(16).also { readFully(input, it) }
        val baseIv = ByteArray(12).also { readFully(input, it) }
        val iter = ByteArray(4).also { readFully(input, it) }
        return GcmChunkIn(input, deriveKey(password, salt, ByteBuffer.wrap(iter).int), baseIv)
    }

    fun readFully(input: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) throw EOFException()
            off += n
        }
    }

    private class GcmChunkOut(private val out: OutputStream, private val key: SecretKey, private val baseIv: ByteArray) : OutputStream() {
        private val buf = ByteArray(CHUNK)
        private var len = 0
        private var counter = 0
        private var closed = false

        override fun write(b: Int) {
            if (len == CHUNK) emit(last = false)
            buf[len++] = b.toByte()
        }

        override fun write(b: ByteArray, off: Int, n: Int) {
            var o = off
            var left = n
            while (left > 0) {
                if (len == CHUNK) emit(last = false)
                val take = minOf(left, CHUNK - len)
                System.arraycopy(b, o, buf, len, take)
                len += take; o += take; left -= take
            }
        }

        private fun emit(last: Boolean) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, chunkIv(baseIv, counter++)))
            cipher.updateAAD(byteArrayOf(if (last) 1 else 0))
            val ct = cipher.doFinal(buf, 0, len)
            out.write(ByteBuffer.allocate(4).putInt(ct.size).array())
            out.write(ct)
            len = 0
        }

        override fun flush() = out.flush()

        override fun close() {
            if (closed) return
            closed = true
            emit(last = true)
            out.flush()
            out.close()
        }
    }

    private class GcmChunkIn(private val input: InputStream, private val key: SecretKey, private val baseIv: ByteArray) : InputStream() {
        private var plain = ByteArray(0)
        private var pos = 0
        private var counter = 0
        private var finished = false
        private var pending: ByteArray? = null

        private fun readChunkBytes(): ByteArray? {
            val lenBytes = ByteArray(4)
            val first = input.read()
            if (first < 0) return null
            lenBytes[0] = first.toByte()
            val rest = ByteArray(3)
            readFully(input, rest)
            System.arraycopy(rest, 0, lenBytes, 1, 3)
            val size = ByteBuffer.wrap(lenBytes).int
            if (size < 16 || size > CHUNK + 64) throw java.io.IOException("Corrupt backup chunk")
            return ByteArray(size).also { readFully(input, it) }
        }

        private fun fill(): Boolean {
            if (finished) return false
            val current = pending ?: readChunkBytes() ?: run { finished = true; throw java.io.IOException("Backup is truncated") }
            val next = readChunkBytes()
            pending = next
            val last = next == null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, chunkIv(baseIv, counter++)))
            cipher.updateAAD(byteArrayOf(if (last) 1 else 0))
            plain = cipher.doFinal(current) // throws on a wrong password or a modified file
            pos = 0
            if (last) finished = true
            return true
        }

        override fun read(): Int {
            while (pos >= plain.size) { if (!fill()) return -1 }
            return plain[pos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, n: Int): Int {
            while (pos >= plain.size) { if (!fill()) return -1 }
            val take = minOf(n, plain.size - pos)
            System.arraycopy(plain, pos, b, off, take)
            pos += take
            return take
        }
    }

    // ── API-key vault ─────────────────────────────────────────────────────────────────

    private val gson = Gson()

    /** Six letters or digits: short enough to remember, so the key derivation is slow on purpose. */
    fun isValidVaultPassword(p: CharSequence) = p.length == 6 && p.all { it.isLetterOrDigit() && it.code < 128 }

    fun sealVault(secrets: JsonObject, password: CharArray): JsonObject {
        val salt = randomBytes(16)
        val iv = randomBytes(12)
        val iterations = 200_000
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(128, iv))
        val data = cipher.doFinal(gson.toJson(secrets).toByteArray(Charsets.UTF_8))
        return JsonObject().apply {
            addProperty("v", 1)
            addProperty("iter", iterations)
            addProperty("salt", android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP))
            addProperty("iv", android.util.Base64.encodeToString(iv, android.util.Base64.NO_WRAP))
            addProperty("data", android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP))
        }
    }

    /** The vault's contents, or null when the password is wrong or the vault is damaged. */
    fun openVault(vault: JsonObject, password: CharArray): JsonObject? = try {
        val salt = android.util.Base64.decode(vault["salt"].asString, android.util.Base64.NO_WRAP)
        val iv = android.util.Base64.decode(vault["iv"].asString, android.util.Base64.NO_WRAP)
        val data = android.util.Base64.decode(vault["data"].asString, android.util.Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, vault["iter"].asInt), GCMParameterSpec(128, iv))
        gson.fromJson(String(cipher.doFinal(data), Charsets.UTF_8), JsonObject::class.java)
    } catch (e: Exception) {
        null
    }
}
