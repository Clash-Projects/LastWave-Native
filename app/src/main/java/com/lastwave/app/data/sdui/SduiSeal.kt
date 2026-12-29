package com.lastwave.app.data.sdui

import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

const val SDUI_HOST = "https://sdui.clashprojects.in"
internal const val SDUI_PREFS = "sdui"

/** Checks that a document came from our server and not from whoever controls the network or the domain. */
object SduiSeal {
    fun key(spki: String): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(spki)))

    /** The payload inside, or null when the signature does not match. */
    fun open(envelope: String, key: PublicKey): String? = runCatching {
        val o = Json.parseToJsonElement(envelope).jsonObject
        val payload = o.getValue("payload").jsonPrimitive.content
        val check = Signature.getInstance("SHA256withECDSA")
        check.initVerify(key)
        check.update(payload.encodeToByteArray())
        payload.takeIf { check.verify(Base64.getDecoder().decode(o.getValue("sig").jsonPrimitive.content)) }
    }.getOrNull()
}
