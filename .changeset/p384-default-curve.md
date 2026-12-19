---
"evervault-android": major
---

Encrypt with P-384 by default. Before, the SDK always encrypted with P-256. P-384 values have a different version segment, and their ephemeral key is 49 bytes (P-256: 33 bytes), so encrypted values and files are longer. To keep the earlier output, set `CustomConfig(curve = Curve.P256)`. Values that you encrypted before still decrypt. When the app's keys do not include a key for the curve, encryption throws `MissingCurveKeyException`. A `CustomConfig.publicKey` must be a key on the configured curve. The P-256 fields of `CageKey` are now nullable, and `CageKey` has P-384 fields.
