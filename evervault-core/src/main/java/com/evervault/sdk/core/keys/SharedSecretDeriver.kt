package com.evervault.sdk.core.keys

import com.evervault.sdk.Curve

internal interface SharedSecretDeriver {
    /** Generates an ephemeral key on [curve] and derives the AES key from it and the app's uncompressed public key. */
    fun deriveSharedSecret(uncompressedAppKey: String, curve: Curve): GeneratedSharedKey
}
