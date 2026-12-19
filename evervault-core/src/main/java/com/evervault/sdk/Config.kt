package com.evervault.sdk

import com.evervault.sdk.core.keys.CageKey
import com.evervault.sdk.core.models.CurveConstants
import com.evervault.sdk.core.models.Secp256r1Constants
import com.evervault.sdk.core.models.Secp384r1Constants

private const val KEYS_URL = "https://keys.evervault.com"
private const val API_URL = "https://api.evervault.com"

private val DEBUG_KEY = CageKey(
    ecdhP256Key = "Al1/Mo85D7t/XvC3I+YYpJvP+OsSyxIbSrhtDhg1SClQ",
    ecdhP256KeyUncompressed = "BF1/Mo85D7t/XvC3I+YYpJvP+OsSyxIbSrhtDhg1SClQ2xdoyGpXYrplO/f8AZ+7cGkUnMF3tzSfLC5Io8BuNyw=",
    isDebugMode = true,
    // TODO(P-384): A placeholder debug key. Nobody has its private key. Replace it with the backend's P-384 debug key
    // if debug values must be decryptable.
    ecdhP384Key = "AqNmYlO6AHK85mJdtUjnCAK/R1o2TlrhdV7TgcfNHRziOFaAle1rr6UR9io9ietfHw==",
    ecdhP384KeyUncompressed = "BKNmYlO6AHK85mJdtUjnCAK/R1o2TlrhdV7TgcfNHRziOFaAle1rr6UR9io9ietfHz3ZGBjURak8YHwqtct4xUq/WGOg+iJEXPd33g/6ij2oItiGBQukwg44vUUc36Aw0A=="
)

private const val MAX_FILE_SIZE_IN_MB = 25

internal data class Config(
    var teamId: String,
    var appId: String,
    var encryption: EncryptionConfig,
    var httpConfig: HttpConfig,
    var debugKey: CageKey = DEBUG_KEY
) {
    constructor(teamId: String, appId: String, configUrls: ConfigUrls, publicKey: String?, curve: Curve = Curve.DEFAULT) : this(
        teamId = teamId,
        appId = appId,
        encryption = EncryptionConfig(publicKey, curve),
        httpConfig = HttpConfig(keysUrl = configUrls.keysUrl, apiUrl = configUrls.apiUrl)
    )
}

/**
 * A data class that represents custom URLs for the Evervault Kotlin Multiplatform SDK configuration.
 *
 * The `ConfigUrls` data class allows you to specify custom URLs for specific configuration options in the Evervault Kotlin Multiplatform SDK.
 */
data class ConfigUrls(
    /**
     * The URL for the custom keys endpoint. Default is the Evervault keys URL.
     */
    var keysUrl: String = KEYS_URL,
    /**
     * The URL for the API.
     */
    var apiUrl: String = API_URL,
)

/**
 * The elliptic curve that the SDK encrypts with. Set it with `CustomConfig.curve`. The default is [P384].
 */
enum class Curve(
    internal val displayName: String,
    internal val jcaName: String,
    internal val evVersion: String,
    internal val aadVersionNumber: Int,
    internal val fileVersionNumber: Byte,
    internal val constants: CurveConstants,
) {
    /** NIST P-256 (secp256r1). Values have the version segment `QkTC`. */
    P256("P-256", "secp256r1", "QkTC", 1, 0x03, Secp256r1Constants()),

    // TODO(P-384): "TODOP384", the AAD version number 2 and the file version number 0x04 are placeholders until the
    // backend defines the P-384 ciphertext format.
    /** NIST P-384 (secp384r1). */
    P384("P-384", "secp384r1", "TODOP384", 2, 0x04, Secp384r1Constants());

    companion object {
        /** The curve that the SDK uses when `CustomConfig.curve` is not set. */
        val DEFAULT = P384
    }
}

internal data class EncryptionConfig(
    var publicKey: String? = null,
    val curve: Curve = Curve.DEFAULT,
    val cipherAlgorithm: String = "aes-256-gcm",
    val keyLength: Int = 32, // bytes
    val ivLength: Int = 12, // bytes
    val authTagLength: Int = 128, // bits
    val publicHash: String = "sha256",
    val maxFileSizeInMB: Int = MAX_FILE_SIZE_IN_MB,
    val maxFileSizeInBytes: Int = MAX_FILE_SIZE_IN_MB * 1024 * 1024
) {
    data class Header(val iss: String, val version: Int)
}

internal data class HttpConfig(var keysUrl: String, var apiUrl: String)
