package com.evervault.sdk.core.exceptions

import com.evervault.sdk.Curve

class MissingCurveKeyException(curve: Curve) : Exception(
    "The app's keys do not include a ${curve.displayName} key. To encrypt with another curve, set `curve` in CustomConfig."
)
