package com.dot.gallery.cloud.tele2drive

import kotlinx.serialization.Serializable
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

@Serializable
data class Tele2DriveVault(
    val v: Int = 1,
    val id: String,
    val sal: String,
    val iv: String,
    val chave: String,
    val tag: String,
    val at: Long = System.currentTimeMillis()
)

/**
 * Pure Kotlin / JCA implementation matching `Tele2Drive-main/src/cifra.js`:
 * - Master key wrapped with scrypt(N=32768, r=8, p=1, dkLen=32) + AES-256-GCM
 * - File payloads encrypted with AES-256-CTR (16-byte random IV, seekable at any byte offset)
 */
object Tele2DriveCrypto {

    private const val SCRYPT_N = 1 shl 15 // 32768
    private const val SCRYPT_R = 8
    private const val SCRYPT_P = 1
    private val TWO_POW_128 = BigInteger.ONE.shiftLeft(128)
    private val random = SecureRandom()

    fun keyFingerprint(masterKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("teledisco-id".toByteArray(Charsets.UTF_8))
        digest.update(masterKey)
        return digest.digest().take(8).joinToString("") { "%02x".format(it) }
    }

    fun createVault(password: String): Pair<ByteArray, Tele2DriveVault> {
        require(password.length >= 6) { "The password must be at least 6 characters." }
        val masterKey = ByteArray(32).also { random.nextBytes(it) }
        return masterKey to wrapMasterKey(masterKey, password)
    }

    fun wrapMasterKey(masterKey: ByteArray, password: String): Tele2DriveVault {
        require(password.length >= 6) { "The password must be at least 6 characters." }
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val derived = deriveScryptKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(derived, "AES"), GCMParameterSpec(128, iv))
        val combined = cipher.doFinal(masterKey) // ciphertext + 16-byte GCM tag
        val encKey = combined.copyOfRange(0, combined.size - 16)
        val tag = combined.copyOfRange(combined.size - 16, combined.size)
        val b64 = Base64.getEncoder()
        return Tele2DriveVault(
            v = 1,
            id = keyFingerprint(masterKey),
            sal = b64.encodeToString(salt),
            iv = b64.encodeToString(iv),
            chave = b64.encodeToString(encKey),
            tag = b64.encodeToString(tag),
            at = System.currentTimeMillis()
        )
    }

    fun openVault(vault: Tele2DriveVault, password: String): ByteArray {
        return try {
            val b64 = Base64.getDecoder()
            val salt = b64.decode(vault.sal)
            val iv = b64.decode(vault.iv)
            val encKey = b64.decode(vault.chave)
            val tag = b64.decode(vault.tag)
            val derived = deriveScryptKey(password, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derived, "AES"), GCMParameterSpec(128, iv))
            cipher.doFinal(encKey + tag)
        } catch (_: Exception) {
            throw SecurityException("Wrong Tele2Drive encryption password.")
        }
    }

    fun randomIvBase64(): String {
        val iv = ByteArray(16).also { random.nextBytes(it) }
        return Base64.getEncoder().encodeToString(iv)
    }

    /** Computes the 16-byte CTR counter block at byte [offset]. */
    fun ctrCounter(ivB64: String, offset: Long): ByteArray {
        val iv = Base64.getDecoder().decode(ivB64)
        require(iv.size == 16) { "Invalid CTR IV length: ${iv.size}" }
        val baseInt = BigInteger(1, iv)
        val blockOffset = BigInteger.valueOf(offset ushr 4)
        val counterInt = baseInt.add(blockOffset).mod(TWO_POW_128)
        val raw = counterInt.toByteArray()
        val out = ByteArray(16)
        when {
            raw.size == 16 -> System.arraycopy(raw, 0, out, 0, 16)
            raw.size > 16 -> System.arraycopy(raw, raw.size - 16, out, 0, 16)
            else -> System.arraycopy(raw, 0, out, 16 - raw.size, raw.size)
        }
        return out
    }

    /** Encrypts or decrypts [input] starting at byte [offset] in the remote part file. */
    fun applyCtr(masterKey: ByteArray, ivB64: String, offset: Long, input: ByteArray, length: Int = input.size): ByteArray {
        if (length <= 0) return ByteArray(0)
        val counter = ctrCounter(ivB64, offset)
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(masterKey, "AES"), IvParameterSpec(counter))
        val skip = (offset and 0x0F).toInt()
        if (skip == 0) {
            return cipher.update(input, 0, length) ?: ByteArray(0)
        }
        val padded = ByteArray(skip + length)
        System.arraycopy(input, 0, padded, skip, length)
        val transformed = cipher.update(padded) ?: return ByteArray(0)
        return transformed.copyOfRange(skip, skip + length)
    }

    fun newStreamEncryptor(masterKey: ByteArray): Pair<String, Cipher> {
        val ivB64 = randomIvBase64()
        val iv = Base64.getDecoder().decode(ivB64)
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKey, "AES"), IvParameterSpec(iv))
        return ivB64 to cipher
    }

    /** RFC 7914 scrypt(password.normalize("NFC"), salt, N=32768, r=8, p=1, dkLen=32). */
    fun deriveScryptKey(password: String, salt: ByteArray, dkLen: Int = 32): ByteArray {
        val normalized = Normalizer.normalize(password, Normalizer.Form.NFC)
        val passBytes = normalized.toByteArray(Charsets.UTF_8)
        val blockSize = 128 * SCRYPT_R // 1024 bytes
        val b = pbkdf2HmacSha256(passBytes, salt, 1, SCRYPT_P * blockSize)
        roMix(b, 0, SCRYPT_R, SCRYPT_N)
        return pbkdf2HmacSha256(passBytes, b, 1, dkLen)
    }

    private fun pbkdf2HmacSha256(password: ByteArray, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val blocks = (dkLen + 31) / 32
        val out = ByteArray(blocks * 32)
        val u = ByteArray(32)
        val blockIdx = ByteArray(4)
        for (i in 1..blocks) {
            blockIdx[0] = (i ushr 24).toByte()
            blockIdx[1] = (i ushr 16).toByte()
            blockIdx[2] = (i ushr 8).toByte()
            blockIdx[3] = i.toByte()
            mac.reset()
            mac.update(salt)
            mac.update(blockIdx)
            System.arraycopy(mac.doFinal(), 0, u, 0, 32)
            val destOffset = (i - 1) * 32
            System.arraycopy(u, 0, out, destOffset, 32)
            for (c in 2..iterations) {
                mac.reset()
                System.arraycopy(mac.doFinal(u), 0, u, 0, 32)
                for (j in 0 until 32) {
                    out[destOffset + j] = out[destOffset + j] xor u[j]
                }
            }
        }
        return out.copyOf(dkLen)
    }

    private fun roMix(b: ByteArray, offset: Int, r: Int, n: Int) {
        val blockBytes = 128 * r
        val x = b.copyOfRange(offset, offset + blockBytes)
        val y = ByteArray(blockBytes)
        val v = Array(n) { ByteArray(blockBytes) }

        for (i in 0 until n) {
            System.arraycopy(x, 0, v[i], 0, blockBytes)
            blockMixSalsa8(x, y, r)
            System.arraycopy(y, 0, x, 0, blockBytes)
        }
        val mask = n - 1
        for (i in 0 until n) {
            val j = integerify(x, r) and mask
            val vj = v[j]
            for (k in 0 until blockBytes) {
                x[k] = x[k] xor vj[k]
            }
            blockMixSalsa8(x, y, r)
            System.arraycopy(y, 0, x, 0, blockBytes)
        }
        System.arraycopy(x, 0, b, offset, blockBytes)
    }

    private fun integerify(b: ByteArray, r: Int): Int {
        val off = (2 * r - 1) * 64
        return (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
    }

    private fun blockMixSalsa8(bin: ByteArray, bout: ByteArray, r: Int) {
        val x = bin.copyOfRange((2 * r - 1) * 64, 2 * r * 64)
        for (i in 0 until 2 * r) {
            val inOff = i * 64
            for (j in 0 until 64) {
                x[j] = x[j] xor bin[inOff + j]
            }
            salsa20_8(x)
            val destOff = if (i % 2 == 0) (i / 2) * 64 else (r + i / 2) * 64
            System.arraycopy(x, 0, bout, destOff, 64)
        }
    }

    private fun salsa20_8(b: ByteArray) {
        val x = IntArray(16)
        val w = IntArray(16)
        for (i in 0 until 16) {
            val o = i * 4
            w[i] = (b[o].toInt() and 0xFF) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)
            x[i] = w[i]
        }
        repeat(4) {
            x[4] = x[4] xor Integer.rotateLeft(x[0] + x[12], 7)
            x[8] = x[8] xor Integer.rotateLeft(x[4] + x[0], 9)
            x[12] = x[12] xor Integer.rotateLeft(x[8] + x[4], 13)
            x[0] = x[0] xor Integer.rotateLeft(x[12] + x[8], 18)

            x[9] = x[9] xor Integer.rotateLeft(x[5] + x[1], 7)
            x[13] = x[13] xor Integer.rotateLeft(x[9] + x[5], 9)
            x[1] = x[1] xor Integer.rotateLeft(x[13] + x[9], 13)
            x[5] = x[5] xor Integer.rotateLeft(x[1] + x[13], 18)

            x[14] = x[14] xor Integer.rotateLeft(x[10] + x[6], 7)
            x[2] = x[2] xor Integer.rotateLeft(x[14] + x[10], 9)
            x[6] = x[6] xor Integer.rotateLeft(x[2] + x[14], 13)
            x[10] = x[10] xor Integer.rotateLeft(x[6] + x[2], 18)

            x[3] = x[3] xor Integer.rotateLeft(x[15] + x[11], 7)
            x[7] = x[7] xor Integer.rotateLeft(x[3] + x[15], 9)
            x[11] = x[11] xor Integer.rotateLeft(x[7] + x[3], 13)
            x[15] = x[15] xor Integer.rotateLeft(x[11] + x[7], 18)

            x[1] = x[1] xor Integer.rotateLeft(x[0] + x[3], 7)
            x[2] = x[2] xor Integer.rotateLeft(x[1] + x[0], 9)
            x[3] = x[3] xor Integer.rotateLeft(x[2] + x[1], 13)
            x[0] = x[0] xor Integer.rotateLeft(x[3] + x[2], 18)

            x[6] = x[6] xor Integer.rotateLeft(x[5] + x[4], 7)
            x[7] = x[7] xor Integer.rotateLeft(x[6] + x[5], 9)
            x[4] = x[4] xor Integer.rotateLeft(x[7] + x[6], 13)
            x[5] = x[5] xor Integer.rotateLeft(x[4] + x[7], 18)

            x[11] = x[11] xor Integer.rotateLeft(x[10] + x[9], 7)
            x[8] = x[8] xor Integer.rotateLeft(x[11] + x[10], 9)
            x[9] = x[9] xor Integer.rotateLeft(x[8] + x[11], 13)
            x[10] = x[10] xor Integer.rotateLeft(x[9] + x[8], 18)

            x[12] = x[12] xor Integer.rotateLeft(x[15] + x[14], 7)
            x[13] = x[13] xor Integer.rotateLeft(x[12] + x[15], 9)
            x[14] = x[14] xor Integer.rotateLeft(x[13] + x[12], 13)
            x[15] = x[15] xor Integer.rotateLeft(x[14] + x[13], 18)
        }
        for (i in 0 until 16) {
            val v = w[i] + x[i]
            val o = i * 4
            b[o] = v.toByte()
            b[o + 1] = (v ushr 8).toByte()
            b[o + 2] = (v ushr 16).toByte()
            b[o + 3] = (v ushr 24).toByte()
        }
    }
}
