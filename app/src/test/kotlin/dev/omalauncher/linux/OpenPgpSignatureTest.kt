package dev.omalauncher.linux

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.crypto.Cipher

class OpenPgpSignatureTest {
    private val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val image = ByteArray(200_000) { (it * 31).toByte() }

    private fun sign(
        data: ByteArray,
        type: Int = 0,
    ): ByteArray {
        val hashed = byteArrayOf(4, type.toByte(), 1, 10, 0, 6, 5, 2, 1, 2, 3, 4)
        val value =
            Signature.getInstance("SHA512withRSA").run {
                initSign(keys.private)
                update(data)
                update(hashed)
                update(byteArrayOf(4, -1, 0, 0, 0, hashed.size.toByte()))
                sign()
            }
        val number = BigInteger(1, value)
        val body =
            bytes {
                write(hashed)
                writeShort(0)
                writeShort(0)
                writeShort(number.bitLength())
                write(number.unsigned())
            }
        return bytes {
            writeByte(0x89)
            writeShort(body.size)
            write(body)
        }
    }

    private fun bytes(write: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).write() }.toByteArray()

    private fun BigInteger.unsigned() = toByteArray().dropWhile { it == 0.toByte() }.toByteArray()

    private fun matches(
        signature: ByteArray,
        data: ByteArray,
    ) = OpenPgpSignature.parse(signature)!!.matches(data.inputStream(), keys.public as RSAPublicKey)

    @Test
    fun `an untouched image matches its signature`() = assertTrue(matches(sign(image), image))

    @Test
    fun `a signature stored without its leading zero byte matches`() {
        val signed = (0 until 5_000).map { "image $it".toByteArray() }.asSequence().map { it to sign(it) }
        val whole = signed.take(20).maxOf { (_, signature) -> signature.size }
        val (data, signature) = signed.first { (_, signature) -> signature.size < whole }
        assertTrue(matches(signature, data))
        assertFalse(matches(signature, data + 0))
    }

    @Test
    fun `one changed byte, a cut or an addition doesn't match`() {
        val signature = sign(image)
        assertFalse(matches(signature, image.copyOf().also { it[100_000]++ }))
        assertFalse(matches(signature, image.copyOf(image.size - 1)))
        assertFalse(matches(signature, image + 0))
    }

    @Test
    fun `another key's signature doesn't match`() {
        assertFalse(OpenPgpSignature.parse(sign(image))!!.matches(image.inputStream(), ArchLinuxArmKey.key))
    }

    @Test
    fun `a changed signature doesn't match`() {
        val signature = sign(image)
        assertFalse(matches(signature.copyOf().also { it[12]++ }, image))
        assertFalse(matches(signature.copyOf().also { it[it.size - 1]++ }, image))
    }

    @Test
    fun `what isn't one whole file signature is refused`() {
        val signature = sign(image)
        assertNull(OpenPgpSignature.parse(ByteArray(0)))
        assertNull(OpenPgpSignature.parse("<!DOCTYPE html><html>sign in to this Wi-Fi</html>".toByteArray()))
        assertNull(OpenPgpSignature.parse(signature.copyOf(signature.size - 1)))
        assertNull(OpenPgpSignature.parse(signature + signature))
        assertNull(OpenPgpSignature.parse(sign(image, type = 1)))
    }

    @Test
    fun `the key is the one with Arch Linux ARM's fingerprint`() {
        val key = ArchLinuxArmKey.key
        val body =
            bytes {
                writeByte(4)
                writeInt(1_390_085_363)
                writeByte(1)
                for (number in listOf(key.modulus, key.publicExponent)) {
                    writeShort(number.bitLength())
                    write(number.unsigned())
                }
            }
        val packet =
            bytes {
                writeByte(0x99)
                writeShort(body.size)
                write(body)
            }
        val fingerprint = MessageDigest.getInstance("SHA-1").digest(packet).joinToString("") { "%02X".format(it) }
        assertEquals("68B3537F39A313B3E574D06777193F152BDBE6A6", fingerprint)
    }

    @Test
    fun `the image of August 2026 was signed with that key`() {
        val file = Base64.getDecoder().decode(RELEASED)
        assertNotNull(OpenPgpSignature.parse(file))
        val opened =
            Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                init(Cipher.DECRYPT_MODE, ArchLinuxArmKey.key)
                doFinal(file.copyOfRange(file.size - 512, file.size))
            }
        assertArrayEquals(byteArrayOf(0x1f, 0x39), opened.copyOfRange(opened.size - 64, opened.size - 62))
    }

    private companion object {
        const val RELEASED =
            "iQIzBAABCgAdFiEEaLNTfzmjE7PldNBndxk/FSvb5qYFAmpzL4YACgkQdxk/FSvb5qYfOQ//Z9DsfVwZvzo6P00SVVtA8ytPTY9D" +
            "j7EPvCab8GO727BMuONflUxUV7fTin6naFD7r34/2dwYX/fEGUzB7QwMBk/yvX2ukbC2kgOmA5R4drc2scPWjDlGpAxYTTNPMXxq" +
            "CjCf9INIt45xVZnt17hE/Xh5IxgKcZeg8/Tz7UMb/g50DTYBcANZFZDjOaX2C8mC1oBwPb8/CYCfgaiUIVqjmY7MuD2RJZxZVBr4" +
            "YGgO9ToeX/NOp2dqTiTEjNjujqFQoJiNhKul07w+j3mdp+Fxk1TZlzrqBu3Q8o4sbsGMKDXeFiVVUcBdm3R2j08iFW3ROUeNdXtU" +
            "HzVCn5ZjpQHhFr92KvPWIT1QCcryx351jWn6W7bY1Nh+wGjFfGJg3wOmHp1VL15y/t4oasUw6Ohknkh+hAQDVw5Zp6WXuBb7vN4v" +
            "7CHFmei6p0Tu0o2ihKHQiykmhUKW3zqnMBGdTBuFwet/pTYPHxImM8xxRCrfuRODkT9Lj7QwTy1aYM+ejTK+TGPyCLpXT6xfMO37" +
            "L3S7EreHnyMu66GGZmYOe9zTK2ZOLAGrqiaLdDigvceBwRnWyHHgnc8q+lhPNu+/u/BfLuG8/Q5DLpjZyq8DIDeB2FiVvXUdGxvX" +
            "GwgTkudp44e9BLNxEnCXalHYRCFHnDuwm0uDxqSJ/epjFfbgu8pnxE8="
    }
}
