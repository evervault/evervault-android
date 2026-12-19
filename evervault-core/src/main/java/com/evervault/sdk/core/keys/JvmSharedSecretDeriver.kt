package com.evervault.sdk.core.keys

import com.evervault.sdk.core.exceptions.Asn1EncodingException
import com.evervault.sdk.Curve
import com.evervault.sdk.core.services.DEREncoder
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.jcajce.provider.asymmetric.ec.BCECPublicKey
import org.bouncycastle.jce.ECNamedCurveTable
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.jce.spec.ECPublicKeySpec
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import javax.crypto.KeyAgreement
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal class JvmSharedSecretDeriver: SharedSecretDeriver {

    private val provider = BouncyCastleProvider()

    override fun deriveSharedSecret(uncompressedAppKey: String, curve: Curve): GeneratedSharedKey {
        val teamKey = getEllipticCurvePublicKeyFrom(uncompressedAppKey, curve)
        return generateSharedKeyBasedOn(teamKey, curve)
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun getEllipticCurvePublicKeyFrom(base64key: String, curve: Curve): PublicKey {
        val publicKeyByteArray = Base64.decode(base64key)
        val spec = ECNamedCurveTable.getParameterSpec(curve.jcaName)
        val point = spec.curve.decodePoint(publicKeyByteArray)
        val publicKeySpec = ECPublicKeySpec(point, spec)

        val keyFactory = KeyFactory.getInstance("ECDH", provider)
        return keyFactory.generatePublic(publicKeySpec)
    }


    private fun generateNewKeyPair(curve: Curve): KeyPair {
        val keyPairGenerator = KeyPairGenerator.getInstance("EC", provider)
        val genParameter = ECGenParameterSpec(curve.jcaName)
        keyPairGenerator.initialize(genParameter, SecureRandom())
        return keyPairGenerator.generateKeyPair()
    }

    private fun generateSharedKeyBasedOn(teamCagePublicKey: PublicKey, curve: Curve): GeneratedSharedKey {
        val keyPair = generateNewKeyPair(curve)

        val agreement: KeyAgreement = KeyAgreement.getInstance("ECDH", provider)
        agreement.init(keyPair.private)
        agreement.doPhase(teamCagePublicKey, true)

        val generatedPublicKey = (keyPair.public as BCECPublicKey).q.getEncoded(true)
        val secret = agreement.generateSecret()

        val padding = ByteBuffer.allocate(4).putInt(1).array()
        val uncompressedKey = (keyPair.public as BCECPublicKey).q.getEncoded(false)

        val derEncoder = DEREncoder(curve.constants)
        val encodedPublicKey: ByteArray = try {
            derEncoder.publicKeyToDer(uncompressedKey)
        } catch (e: Exception) {
            throw Asn1EncodingException
        }

        val concatSecret = ByteBuffer.allocate(secret.size + padding.size + encodedPublicKey.size)
            .put(secret)
            .put(padding)
            .put(encodedPublicKey)
            .array()


        // TODO(P-384): The KDF uses SHA-256 for every curve. It must match the backend's KDF for P-384.
        val sha256 = SHA256Digest()
        val hash = ByteArray(sha256.digestSize)
        sha256.update(concatSecret, 0, concatSecret.size)
        sha256.doFinal(hash, 0)

        return GeneratedSharedKey(
            generatedEcdhKey = generatedPublicKey,
            sharedKey = hash,
        )
    }
}
