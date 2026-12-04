package com.lastwave.app.data.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArtifyAuthApi @Inject constructor(
    private val client: OkHttpClient,
) {
    suspend fun emailRegister(email: String, password: String) =
        post("auth/email/register", JSONObject().put("email", email).put("password", password))

    suspend fun emailVerify(email: String, code: String) =
        post("auth/email/verify", JSONObject().put("email", email).put("code", code))

    suspend fun emailLogin(email: String, password: String) =
        post("auth/email/login", JSONObject().put("email", email).put("password", password))

    suspend fun discordStart(): JSONObject = request("GET", "auth/discord/start")

    suspend fun discordExchange(code: String) =
        post("auth/discord/exchange", JSONObject().put("code", code))

    suspend fun changePassword(token: String, current: String, next: String) =
        post("auth/password/change", JSONObject().put("current_password", current).put("new_password", next), token)

    suspend fun me(token: String) = request("GET", "auth/me", token)

    private suspend fun post(path: String, body: JSONObject, token: String? = null) =
        request("POST", path, token, body)

    private suspend fun request(method: String, path: String, token: String? = null, body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url("$BASE_URL$path").header("Accept", "application/json")
            if (token != null) builder.header("Authorization", "Bearer $token")
            if (method == "POST") {
                builder.post((body ?: JSONObject()).toString().toRequestBody(JSON_MEDIA_TYPE))
            } else builder.get()

            client.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val payload = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!response.isSuccessful) {
                    throw IllegalStateException(payload.optString("error").ifBlank { "Artify sign-in failed (${response.code})." })
                }
                payload
            }
        }

    companion object {
        const val BASE_URL = "https://artify-auth-api-git-artify-login-branding-multirelease-chawal.vercel.app/api/"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
