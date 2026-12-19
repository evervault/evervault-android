package com.evervault.sdk.test

import com.evervault.sdk.EncryptionConfig
import com.evervault.sdk.EvervaultFactory
import com.evervault.sdk.core.keys.CageKey
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EncryptionTimestampTest {
    private val key = CageKey("BF1/Mo85D7t/XvC3I+YYpJvP+OsSyxIbSrhtDhg1SClQ2xdoyGpXYrplO/f8AZ+7cGkUnMF3tzSfLC5Io8BuNyw=")

    // Encrypts a string, then decrypts it with the derived key and returns the metadata map's bytes.
    @OptIn(ExperimentalEncodingApi::class)
    private fun encryptedMetadata(): ByteArray {
        val shared = EvervaultFactory.createSharedSecretDeriver().deriveSharedSecret(key)
        val teamKey = Base64.decode(key.ecdhP256Key)
        val cipher = EvervaultFactory.createDataCipherFactory()
            .createCipher(teamKey, shared.generatedEcdhKey, shared.sharedKey, false, EncryptionConfig())
        val encrypted = cipher.encrypt("Big Secret".toByteArray(), null, "String")

        // The v2 AAD: string data type (0) and AAD version 1, the ephemeral key, then the app key.
        val aad = byteArrayOf(0x01) + shared.generatedEcdhKey + teamKey
        val gcm = Cipher.getInstance("AES/GCM/NoPadding")
        gcm.init(Cipher.DECRYPT_MODE, SecretKeySpec(shared.sharedKey, "AES"), GCMParameterSpec(128, encrypted.keyIv))
        gcm.updateAAD(aad)
        val plaintext = gcm.doFinal(encrypted.data)
        val metadataLength = ByteBuffer.wrap(plaintext, 0, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
        assertEquals("Big Secret", String(plaintext, 2 + metadataLength, plaintext.size - 2 - metadataLength))
        return plaintext.copyOfRange(2, 2 + metadataLength)
    }

    @Test
    fun theMetadataTimestampIsABigEndianUint32() {
        val before = System.currentTimeMillis() / 1000
        val metadata = encryptedMetadata()
        val after = System.currentTimeMillis() / 1000

        // After "eo" => origin: "et" (0xA2 'e' 't'), then 0xCE and a big-endian uint32, as MessagePack defines it.
        assertContentEquals(byteArrayOf(0xA2.toByte(), 'e'.code.toByte(), 't'.code.toByte(), 0xCE.toByte()), metadata.copyOfRange(5, 9))
        val timestamp = ByteBuffer.wrap(metadata, 9, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
        assertTrue(timestamp in before..after, "timestamp $timestamp is not between $before and $after")
    }
}
