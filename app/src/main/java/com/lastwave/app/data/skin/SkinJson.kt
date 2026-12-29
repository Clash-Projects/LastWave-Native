package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull

internal fun JsonObject.obj(key: String) = this[key] as? JsonObject
internal fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
internal fun JsonObject.float(key: String) = (this[key] as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() }
internal fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.path(key: String) = SkinParser.sanitizePath(string(key))
