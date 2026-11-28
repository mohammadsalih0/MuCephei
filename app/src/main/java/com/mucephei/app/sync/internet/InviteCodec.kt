package com.mucephei.app.sync.internet

import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seals the connection details that two phones swap by QR code, photo or pasted text.
 *
 * An invite holds the WebRTC session description (public addresses, security fingerprint). It is compressed and
 * encrypted with AES-256-GCM using a key stretched (PBKDF2-HMAC-SHA256, 200,000 rounds) from the room code, which
 * people share separately. So the invite is unreadable without the code, and if anyone changes it on the way (for
 * example to swap in their own security fingerprint) opening it fails instead of connecting to the wrong device.
 */
object InviteCodec {
    const val PREFIX = "MCI1."

    enum class Kind(val tag: Int) { OFFER(1), ANSWER(2) }

    /** Something the person can fix: wrong code, wrong kind of invite, damaged text. */
    class InviteException(message: String) : Exception(message)

    private const val ITERATIONS = 200_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BYTES = 16
    private const val MAX_SDP_BYTES = 64 * 1024
    private val AAD = "mucephei-invite-v1".toByteArray(Charsets.US_ASCII)
    private const val B64 = Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
    private val random = SecureRandom()

    private fun deriveKey(code: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(code.trim().toCharArray(), salt, ITERATIONS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun seal(kind: Kind, sdp: String, code: String): String {
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val plain = ByteArrayOutputStream().also { out ->
            out.write(kind.tag)
            GZIPOutputStream(out).use { it.write(sdp.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(code, salt), GCMParameterSpec(TAG_BYTES * 8, iv))
        cipher.updateAAD(AAD)
        val sealed = cipher.doFinal(plain)
        return PREFIX + Base64.encodeToString(salt + iv + sealed, B64)
    }

    /** Returns the kind and the session description, or throws [InviteException] with a message for the person. */
    fun open(text: String, code: String): Pair<Kind, String> {
        val clean = text.trim().filterNot { it.isWhitespace() }
        if (!clean.startsWith(PREFIX)) throw InviteException("That is not a MuCephei invite.")
        val raw = try {
            Base64.decode(clean.removePrefix(PREFIX), B64)
        } catch (e: IllegalArgumentException) {
            throw InviteException("The invite is damaged. Ask for it again.")
        }
        if (raw.size < SALT_BYTES + IV_BYTES + TAG_BYTES + 2) throw InviteException("The invite is damaged. Ask for it again.")
        val salt = raw.copyOfRange(0, SALT_BYTES)
        val iv = raw.copyOfRange(SALT_BYTES, SALT_BYTES + IV_BYTES)
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(code, salt), GCMParameterSpec(TAG_BYTES * 8, iv))
            cipher.updateAAD(AAD)
            cipher.doFinal(raw, SALT_BYTES + IV_BYTES, raw.size - SALT_BYTES - IV_BYTES)
        } catch (e: GeneralSecurityException) {
            throw InviteException("Wrong room code, or the invite was changed on the way.")
        }
        val kind = Kind.values().firstOrNull { it.tag == (plain[0].toInt() and 0xFF) }
            ?: throw InviteException("The invite is damaged. Ask for it again.")
        val sdp = try {
            GZIPInputStream(ByteArrayInputStream(plain, 1, plain.size - 1)).use { gz ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (true) {
                    val n = gz.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_SDP_BYTES) throw InviteException("The invite is damaged. Ask for it again.")
                }
                out.toString(Charsets.UTF_8.name())
            }
        } catch (e: InviteException) {
            throw e
        } catch (e: Exception) {
            throw InviteException("The invite is damaged. Ask for it again.")
        }
        return kind to sdp
    }
}
