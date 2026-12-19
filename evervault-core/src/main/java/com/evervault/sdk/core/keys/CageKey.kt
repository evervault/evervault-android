package com.evervault.sdk.core.keys

import com.evervault.sdk.Curve
import com.evervault.sdk.core.utils.ecPointCompress
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class CageKey(
    val ecdhP256Key: String?,
    val ecdhP256KeyUncompressed: String?,
    val isDebugMode: Boolean,
    val ecdhP384Key: String? = null,
    val ecdhP384KeyUncompressed: String? = null
) {

    /**
     * Makes a key from an uncompressed public key. The length of the key gives its curve: 65 bytes for P-256, and
     * 97 bytes for P-384.
     */
    @OptIn(ExperimentalEncodingApi::class)
    constructor(publicKey: String, isDebugMode: Boolean = false) : this(
        uncompressed = publicKey,
        curve = curveOfUncompressedKey(Base64.decode(publicKey)),
        isDebugMode = isDebugMode
    )

    @OptIn(ExperimentalEncodingApi::class)
    private constructor(uncompressed: String, curve: Curve, isDebugMode: Boolean) : this(
        ecdhP256Key = if (curve == Curve.P256) compress(uncompressed) else null,
        ecdhP256KeyUncompressed = if (curve == Curve.P256) uncompressed else null,
        isDebugMode = isDebugMode,
        ecdhP384Key = if (curve == Curve.P384) compress(uncompressed) else null,
        ecdhP384KeyUncompressed = if (curve == Curve.P384) uncompressed else null
    )

    /** The compressed and uncompressed keys for [curve], or null if this key does not include them. */
    internal fun keysFor(curve: Curve): Pair<String, String>? {
        val (compressed, uncompressed) = when (curve) {
            Curve.P256 -> ecdhP256Key to ecdhP256KeyUncompressed
            Curve.P384 -> ecdhP384Key to ecdhP384KeyUncompressed
        }
        if (compressed.isNullOrEmpty() || uncompressed.isNullOrEmpty()) {
            return null
        }
        return compressed to uncompressed
    }
}

@OptIn(ExperimentalEncodingApi::class)
private fun compress(uncompressed: String): String =
    Base64.encode(ecPointCompress(ecdhRawPublicKey = Base64.decode(uncompressed)))

private fun curveOfUncompressedKey(key: ByteArray): Curve = when (key.size) {
    65 -> Curve.P256
    97 -> Curve.P384
    else -> throw IllegalArgumentException(
        "The public key is ${key.size} bytes. An uncompressed P-256 key is 65 bytes, and a P-384 key is 97 bytes."
    )
}
