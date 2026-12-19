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

class EncryptionOriginTest {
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
    fun theMetadataHasTheAndroidSdkOrigin() {
        // A map with 2 items, then "eo" => 12 (`SdkAndroid` in the backend's `EncryptionOrigin`).
        val metadata = encryptedMetadata()
        assertContentEquals(byteArrayOf(0x82.toByte(), 0xA2.toByte(), 'e'.code.toByte(), 'o'.code.toByte(), 12), metadata.copyOfRange(0, 5))
    }
}
