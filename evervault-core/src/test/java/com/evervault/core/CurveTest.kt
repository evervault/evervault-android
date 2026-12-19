package com.evervault.sdk.core

import com.evervault.sdk.Config
import com.evervault.sdk.ConfigUrls
import com.evervault.sdk.Curve
import com.evervault.sdk.core.exceptions.MissingCurveKeyException
import com.evervault.sdk.core.keys.CageKey
import com.evervault.sdk.core.keys.JvmSharedSecretDeriver
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Decrypts the SDK's output with the JDK's own EC and AES providers, without the SDK's crypto code. The KDF input is
 * the ephemeral key in a SubjectPublicKeyInfo with explicit curve parameters. These prefixes are from
 * `openssl ec -pubout -param_enc explicit -outform DER`, not from the SDK's curve constants.
 */
class CurveTest {
    private companion object {
        const val P256_EXPLICIT_SPKI_PREFIX =
            "3082014b3082010306072a8648ce3d02013081f7020101302c06072a8648ce3d0101022100ffffffff00000001000000" +
            "000000000000000000ffffffffffffffffffffffff305b0420ffffffff00000001000000000000000000000000ffffff" +
            "fffffffffffffffffc04205ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b031500c49d" +
            "360886e704936a6678e1139d26b7819f7e900441046b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a139" +
            "45d898c2964fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5022100ffffffff00000000" +
            "ffffffffffffffffbce6faada7179e84f3b9cac2fc632551020101034200"
        const val P384_EXPLICIT_SPKI_PREFIX =
            "308201cc3082016406072a8648ce3d020130820157020101303c06072a8648ce3d0101023100ffffffffffffffffffff" +
            "fffffffffffffffffffffffffffffffffffffffffffeffffffff0000000000000000ffffffff307b0430ffffffffffff" +
            "fffffffffffffffffffffffffffffffffffffffffffffffffffeffffffff0000000000000000fffffffc0430b3312fa7" +
            "e23ee7e4988e056be3f82d19181d9c6efe8141120314088f5013875ac656398d8a2ed19d2a85c8edd3ec2aef031500a3" +
            "35926aa319a27a1d00896a6773a4827acdac73046104aa87ca22be8b05378eb1c71ef320ad746e1d3b628ba79b9859f7" +
            "41e082542a385502f25dbf55296c3a545e3872760ab73617de4a96262c6f5d9e98bf9292dc29f8f41dbd289a147ce9da" +
            "3113b5f0b8c00a60b1ce1d7e819d7a431d7c90ea0e5f023100ffffffffffffffffffffffffffffffffffffffffffffff" +
            "ffc7634d81f4372ddf581a0db248b0a77aecec196accc52973020101036200"
    }

    private class AppKey(curveName: String) {
        val keyPair: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(curveName)) }.generateKeyPair()
        val public = keyPair.public as ECPublicKey
        val params: ECParameterSpec = public.params
        val length = (params.curve.field.fieldSize + 7) / 8
        val compressed: ByteArray = byteArrayOf(if (public.w.affineY.testBit(0)) 3 else 2) + unsigned(public.w.affineX, length)
        val uncompressedBase64: String =
            Base64.getEncoder().encodeToString(byteArrayOf(4) + unsigned(public.w.affineX, length) + unsigned(public.w.affineY, length))
    }

    private fun cryptoFor(appKey: AppKey, curve: Curve) = runTestReturning {
        val config = Config(teamId = "team", appId = "app", configUrls = ConfigUrls(), publicKey = appKey.uncompressedBase64, curve = curve)
        cryptoLoader(config).loadCipher()
    }

    private fun cryptoLoader(config: Config, debug: Boolean = false) = CryptoLoader(
        config = config,
        http = Http(config.httpConfig, config.teamId, config.appId, "default"),
        sharedSecretDeriver = JvmSharedSecretDeriver(),
        dataCipherFactory = JvmDataCipher.Factory,
        isInDebugMode = debug
    )

    private fun <T> runTestReturning(block: suspend () -> T): T {
        var result: T? = null
        runTest { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private class Opened(val metadata: ByteArray, val value: ByteArray)

    // Decrypts a value in the format with metadata. `aadVersion` is the low 4 bits of the AAD's first byte.
    private fun open(appKey: AppKey, spkiPrefix: String, iv: ByteArray, ephemeral: ByteArray, payload: ByteArray, aad: ByteArray): Opened {
        val ephemeralPoint = decompress(ephemeral, appKey.params)
        val ephemeralKey = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ephemeralPoint, appKey.params))
        val agreement = KeyAgreement.getInstance("ECDH").apply {
            init(appKey.keyPair.private)
            doPhase(ephemeralKey, true)
        }
        val kdfInput = ByteArrayOutputStream().apply {
            write(agreement.generateSecret())
            write(byteArrayOf(0, 0, 0, 1))
            write(hexToBytes(spkiPrefix))
            write(byteArrayOf(4) + unsigned(ephemeralPoint.affineX, appKey.length) + unsigned(ephemeralPoint.affineY, appKey.length))
        }
        val aesKey = MessageDigest.getInstance("SHA-256").digest(kdfInput.toByteArray())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val plaintext = cipher.doFinal(payload)
        val metadataLength = ByteBuffer.wrap(plaintext, 0, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
        return Opened(plaintext.copyOfRange(2, 2 + metadataLength), plaintext.copyOfRange(2 + metadataLength, plaintext.size))
    }

    private fun openString(appKey: AppKey, spkiPrefix: String, encrypted: String, dataTypeNumber: Int, aadVersion: Int): Opened {
        val parts = encrypted.split(":")
        val offset = parts.size - 4
        val iv = decode(parts[offset])
        val ephemeral = decode(parts[offset + 1])
        val aad = byteArrayOf(((dataTypeNumber shl 4) or aadVersion).toByte()) + ephemeral + appKey.compressed
        return open(appKey, spkiPrefix, iv, ephemeral, decode(parts[offset + 2]), aad)
    }

    @Test
    fun theDefaultCurveIsP384() {
        assertEquals(Curve.P384, Curve.DEFAULT)
        assertEquals(Curve.P384, com.evervault.sdk.CustomConfig().curve)
    }

    @Test
    fun encryptsStringsWithP384() {
        val appKey = AppKey("secp384r1")
        val encrypted = cryptoFor(appKey, Curve.P384).encryptString("Big Secret", DataType.STRING, null, "String")

        val parts = encrypted.split(":")
        // TODO(P-384): "TODOP384" and the AAD version number 2 are placeholders. Keep them the same as in the SDK.
        assertEquals(listOf("ev", "TODOP384"), parts.subList(0, 2))
        assertEquals(6, parts.size)
        assertEquals(49, decode(parts[3]).size)
        val opened = openString(appKey, P384_EXPLICIT_SPKI_PREFIX, encrypted, 0, 2)
        assertEquals("Big Secret", String(opened.value))
        // A map with 2 items: "eo" and "et".
        assertContentEquals(byteArrayOf(0x82.toByte(), 0xA2.toByte(), 'e'.code.toByte(), 'o'.code.toByte()), opened.metadata.copyOfRange(0, 4))
    }

    @Test
    fun encryptsNumbersWithP384() {
        val appKey = AppKey("secp384r1")
        val encrypted = cryptoFor(appKey, Curve.P384).encryptString("123", DataType.NUMBER, null, "Number")
        assertTrue(encrypted.startsWith("ev:TODOP384:number:"), encrypted)
        assertEquals("123", String(openString(appKey, P384_EXPLICIT_SPKI_PREFIX, encrypted, 1, 2).value))
    }

    @Test
    fun encryptsFilesWithP384() {
        val appKey = AppKey("secp384r1")
        val file = cryptoFor(appKey, Curve.P384).encryptData("file contents".toByteArray(), null, null)

        assertContentEquals("%EVENC".toByteArray(), file.copyOfRange(0, 6))
        // TODO(P-384): The file version number 0x04 is a placeholder.
        assertEquals(0x04, file[6].toInt())
        val dataOffset = ByteBuffer.wrap(file, 7, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
        assertEquals(6 + 1 + 2 + 49 + 12 + 1, dataOffset)
        val ephemeral = file.copyOfRange(9, 58)
        val iv = file.copyOfRange(58, 70)
        val payload = file.copyOfRange(dataOffset, file.size - 4)
        val opened = open(appKey, P384_EXPLICIT_SPKI_PREFIX, iv, ephemeral, payload, appKey.compressed)
        assertEquals("file contents", String(opened.value))
    }

    @Test
    fun encryptsWithP256AsBefore() {
        val appKey = AppKey("secp256r1")
        val crypto = cryptoFor(appKey, Curve.P256)

        val encrypted = crypto.encryptString("Big Secret", DataType.STRING, null, "String")
        assertTrue(encrypted.startsWith("ev:QkTC:"), encrypted)
        assertEquals("Big Secret", String(openString(appKey, P256_EXPLICIT_SPKI_PREFIX, encrypted, 0, 1).value))

        val file = crypto.encryptData("file contents".toByteArray(), null, null)
        assertEquals(0x03, file[6].toInt())
        assertEquals(55, ByteBuffer.wrap(file, 7, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt())
    }

    @Test
    fun failsWhenThePublicKeyIsOnAnotherCurve() {
        val appKey = AppKey("secp256r1")
        assertFailsWith<MissingCurveKeyException> { cryptoFor(appKey, Curve.P384) }
    }

    @Test
    fun failsWhenTheAppHasNoKeyForTheCurve() {
        val config = Config(teamId = "team", appId = "app", configUrls = ConfigUrls(), publicKey = null, curve = Curve.P384)
        val appKey = AppKey("secp256r1")
        config.debugKey = CageKey(publicKey = appKey.uncompressedBase64, isDebugMode = true)

        val error = assertFailsWith<MissingCurveKeyException> {
            runTestReturning { cryptoLoader(config, debug = true).loadCipher() }
        }
        assertTrue(error.message!!.contains("do not include a P-384 key"), error.message)
    }

    @Test
    fun debugModeEncryptsWithTheDefaultCurve() {
        val config = Config(teamId = "team", appId = "app", configUrls = ConfigUrls(), publicKey = null)
        val encrypted = runTestReturning { cryptoLoader(config, debug = true).loadCipher() }
            .encryptString("Big Secret", DataType.STRING, null, "String")
        assertTrue(encrypted.startsWith("ev:debug:TODOP384:"), encrypted)
    }

    @Test
    fun aPublicKeyGivesItsCurveByItsLength() {
        val p384 = CageKey(publicKey = AppKey("secp384r1").uncompressedBase64)
        assertEquals(null, p384.keysFor(Curve.P256))
        assertEquals(p384.ecdhP384KeyUncompressed, p384.keysFor(Curve.P384)?.second)

        val p256 = CageKey(publicKey = AppKey("secp256r1").uncompressedBase64)
        assertEquals(null, p256.keysFor(Curve.P384))

        assertFailsWith<IllegalArgumentException> { CageKey(publicKey = Base64.getEncoder().encodeToString(ByteArray(33))) }
    }
}

private fun decode(value: String): ByteArray = Base64.getDecoder().decode(value)

private fun unsigned(value: BigInteger, length: Int): ByteArray {
    val bytes = value.toByteArray()
    val result = ByteArray(length)
    val copy = minOf(bytes.size, length)
    System.arraycopy(bytes, bytes.size - copy, result, length - copy, copy)
    return result
}

// For curves with p = 3 (mod 4), which includes P-256 and P-384.
private fun decompress(point: ByteArray, params: ECParameterSpec): ECPoint {
    val p = (params.curve.field as ECFieldFp).p
    val x = BigInteger(1, point.copyOfRange(1, point.size))
    val rhs = x.pow(3).add(params.curve.a.multiply(x)).add(params.curve.b).mod(p)
    var y = rhs.modPow(p.add(BigInteger.ONE).shiftRight(2), p)
    assertEquals(rhs, y.pow(2).mod(p), "the ephemeral key is not on the curve")
    if (y.testBit(0) != (point[0].toInt() == 3)) {
        y = p.subtract(y)
    }
    return ECPoint(x, y)
}

private fun hexToBytes(hex: String): ByteArray = ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
