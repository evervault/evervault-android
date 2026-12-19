package com.evervault.sdk.core.models

/** The explicit parameters of a curve, in hex. The KDF puts them in the DER encoding of the ephemeral public key. */
interface CurveConstants {
    val p: String
    val a: String
    val b: String
    val seed: String
    val generator: String
    val n: String
    val h: String
}
