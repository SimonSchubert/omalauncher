package dev.omalauncher.pp.backup

import androidx.annotation.WorkerThread
import dev.omalauncher.pp.upgrade.Versioned
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPassword : IOException("wrong password")

typealias WidgetKeys = Map<String, ByteArray>

object BackupKeys {
    const val MIN_PASSWORD = 8
    private const val VERSION = 1
    private const val ITERATIONS = 600_000
    private const val MAX_ITERATIONS = 5_000_000
    private const val CIPHER = "AES/GCM/NoPadding"

    @WorkerThread
    fun lock(
        keys: WidgetKeys,
        password: String,
        iterations: Int = ITERATIONS,
    ): String {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val plain = JSONObject(keys.mapValues { encode(it.value) }).toString().toByteArray()
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key(password, salt, iterations)) }
        val data = cipher.doFinal(plain)
        return Versioned.write(
            VERSION,
            JSONObject().put("iterations", iterations).put("salt", encode(salt)).put("iv", encode(cipher.iv)).put("data", encode(data)),
        )
    }

    @WorkerThread
    fun unlock(
        text: String,
        password: String,
    ): WidgetKeys =
        try {
            val file = Versioned.read(text, VERSION) as JSONObject
            val iterations = file.getInt("iterations")
            require(iterations in 1..MAX_ITERATIONS)
            val key = key(password, decode(file.getString("salt")), iterations)
            val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, decode(file.getString("iv")))) }
            val keys = JSONObject(cipher.doFinal(decode(file.getString("data"))).decodeToString())
            keys.keys().asSequence().associateWith { decode(keys.getString(it)) }
        } catch (_: AEADBadTagException) {
            throw WrongPassword()
        } catch (e: Exception) {
            throw NotABackup(e)
        }

    fun isFilled(unsealed: ByteArray): Boolean =
        runCatching {
            val secrets = JSONObject(unsealed.decodeToString())
            secrets.keys().asSequence().any { name -> secrets.getJSONObject(name).let { !it.isNull("value") && it.get("value") != "" } }
        }.getOrDefault(false)

    private fun key(
        password: String,
        salt: ByteArray,
        iterations: Int,
    ): SecretKeySpec {
        val spec = PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(), salt, iterations, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String) = Base64.getDecoder().decode(text)
}
