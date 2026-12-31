package dev.omalauncher.linux

import java.io.DataInputStream
import java.io.InputStream
import java.security.KeyFactory
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

private const val SIGNATURE_PACKET = 2
private const val VERSION = 4
private const val BINARY_DOCUMENT = 0
private const val RSA = 1

internal class OpenPgpSignature private constructor(
    private val algorithm: String,
    private val hashed: ByteArray,
    private val value: ByteArray,
) {
    fun matches(
        data: InputStream,
        key: RSAPublicKey,
        onChunk: () -> Unit = {},
    ): Boolean {
        val signature = Signature.getInstance(algorithm)
        signature.initVerify(key)
        val buffer = ByteArray(1 shl 16)
        while (true) {
            onChunk()
            val n = data.read(buffer)
            if (n < 0) break
            signature.update(buffer, 0, n)
        }
        signature.update(hashed)
        signature.update(byteArrayOf(VERSION.toByte(), 0xff.toByte()))
        signature.update(ByteArray(4) { (hashed.size ushr (24 - 8 * it)).toByte() })
        return runCatching { signature.verify(value.zeroPadded((key.modulus.bitLength() + 7) / 8)) }.getOrDefault(false)
    }

    private fun ByteArray.zeroPadded(size: Int) = ByteArray((size - this.size).coerceAtLeast(0)) + this

    companion object {
        fun parse(file: ByteArray): OpenPgpSignature? = runCatching { read(file) }.getOrNull()

        private fun read(file: ByteArray): OpenPgpSignature {
            val body = packetBody(DataInputStream(file.inputStream()))
            val packet = DataInputStream(body.inputStream())
            require(packet.readUnsignedByte() == VERSION)
            require(packet.readUnsignedByte() == BINARY_DOCUMENT)
            require(packet.readUnsignedByte() == RSA)
            val algorithm =
                when (packet.readUnsignedByte()) {
                    8 -> "SHA256withRSA"
                    9 -> "SHA384withRSA"
                    10 -> "SHA512withRSA"
                    else -> throw IllegalArgumentException("hash")
                }
            packet.block(packet.readUnsignedShort())
            val hashed = body.copyOf(body.size - packet.available())
            packet.block(packet.readUnsignedShort())
            packet.readUnsignedShort()
            val value = packet.block((packet.readUnsignedShort() + 7) / 8)
            require(packet.available() == 0)
            return OpenPgpSignature(algorithm, hashed, value)
        }

        private fun packetBody(file: DataInputStream): ByteArray {
            val header = file.readUnsignedByte()
            require(header and 0xc0 == 0x80 && header shr 2 and 0xf == SIGNATURE_PACKET)
            val length =
                when (header and 3) {
                    0 -> file.readUnsignedByte()
                    1 -> file.readUnsignedShort()
                    2 -> file.readInt()
                    else -> throw IllegalArgumentException("length")
                }
            require(length == file.available())
            return file.block(length)
        }

        private fun DataInputStream.block(size: Int): ByteArray {
            require(size <= available())
            return ByteArray(size).also(::readFully)
        }
    }
}

internal object ArchLinuxArmKey {
    val key: RSAPublicKey by lazy {
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(ENCODED))) as RSAPublicKey
    }

    private const val ENCODED =
        "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAzQdlwoSUKZUMGwHJfMJIbD2TqMxocVGDvgVRBebyo8XDc3kee3I49b3k" +
        "sOGjJhL9NzJAR4vSsspNsClJBR7k8eAwOWcZ07ftknBHsxBXJhKC7EWInXkN+bWFmhY6Y2Qy20eG6dBLpgovM78cEIV5dcuJkWbQ" +
        "Ql/M+KLXYF5PHQVEiSbB4CbJkaG8zawQxhK+eZzW0/PAcVXBt/YnRG/1TjqktuK6IDSb5EFHUcJrvARm0liPyGiwdFnN3DBDGAn+" +
        "U4xMEvR7Er1DpnVhOkVom6Z2kKffwgtjx4z9UJ128t29bQOJzZtyJD/B6sKXiK0i94V0hijJ96/A/0opdZH1NVOZ5ZdMpNYRaAH1" +
        "SuAFhL3Fx6stwcA2GtYsooqhsZjUcoiuvBGZXNtLhoxvxrDScfv7QKlkzlvLCSa6fmBk/9O7h9okT4r41gHrYIoesZZm25LJCpuI" +
        "UCPrKM1hTm0Mz3vUdZTS353Bl8cTlpJLxpW3WVV2Jz0in+nRfh/pWS40r4Uc505c/ozPzrv/W5s39JLybenziOGkfGXrHlxCX8aQ" +
        "NAXW8Wq4z1Kz4/V1S7u+WxVzM3kSBFt8y3fTohwJ8Xy5Zv1g8HNM2IySMlNFfylYWMeyqpjZQ+c6YOICIfp+dzqUmT7CwlscGv+c" +
        "vMPByzhKWUQfzeqHJsyEkoqllJcCAwEAAQ=="
}
