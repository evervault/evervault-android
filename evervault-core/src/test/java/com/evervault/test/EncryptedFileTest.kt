package com.evervault.sdk.test

import com.evervault.sdk.EncryptionConfig
import com.evervault.sdk.EvervaultFactory
import com.evervault.sdk.core.keys.CageKey
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals

class EncryptedFileTest {
    private val key = CageKey("BF1/Mo85D7t/XvC3I+YYpJvP+OsSyxIbSrhtDhg1SClQ2xdoyGpXYrplO/f8AZ+7cGkUnMF3tzSfLC5Io8BuNyw=")

    // The backend decrypts a file's data and returns the bytes as they are, so they must be exactly the file.
    @OptIn(ExperimentalEncodingApi::class)
    private fun assertFileDecryptsToItself(dataType: String?) {
        val shared = EvervaultFactory.createSharedSecretDeriver().deriveSharedSecret(key)
        val teamKey = Base64.decode(key.ecdhP256Key)
        val cipher = EvervaultFactory.createDataCipherFactory()
            .createCipher(teamKey, shared.generatedEcdhKey, shared.sharedKey, false, EncryptionConfig())
        val file = "file contents".toByteArray()
        val encrypted = cipher.encrypt(file, null, dataType)

        // A file's AAD is the app key.
        val gcm = Cipher.getInstance("AES/GCM/NoPadding")
        gcm.init(Cipher.DECRYPT_MODE, SecretKeySpec(shared.sharedKey, "AES"), GCMParameterSpec(128, encrypted.keyIv))
        gcm.updateAAD(teamKey)
        assertContentEquals(file, gcm.doFinal(encrypted.data))
    }

    @Test
    fun aFileHasNoMetadata() {
        // `Crypto.encryptData` passes no data type.
        assertFileDecryptsToItself(null)
    }

    @Test
    fun aByteArrayHasNoMetadata() {
        assertFileDecryptsToItself("ByteArray")
    }
}
