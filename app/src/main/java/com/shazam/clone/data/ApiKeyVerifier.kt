package com.shazam.clone.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

enum class ApiKeyKind(val label: String) {
    GEMINI("Gemini"),
    BETTER_LYRICS("BetterLyrics"),
    AUDD("AudD"),
    DISCOGS("Discogs"),
    LAST_FM("Last.fm"),
    MUSIXMATCH("Musixmatch"),
}

sealed class ApiKeyVerifyState {
    data object Idle : ApiKeyVerifyState()
    data object Checking : ApiKeyVerifyState()
    data class Valid(val message: String) : ApiKeyVerifyState()
    data class Invalid(val message: String) : ApiKeyVerifyState()
    data class Warning(val message: String) : ApiKeyVerifyState()
}

object ApiKeyVerifier {

    val GEMINI_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-2.5-flash",
    )

    suspend fun verify(kind: ApiKeyKind, rawKey: String): ApiKeyVerifyState =
        withContext(Dispatchers.IO) {
            val key = rawKey.trim()
            if (key.isEmpty()) {
                return@withContext if (kind == ApiKeyKind.BETTER_LYRICS) {
                    ApiKeyVerifyState.Warning("Blank — free cached mode is active.")
                } else {
                    ApiKeyVerifyState.Invalid("Enter a ${kind.label} key first.")
                }
            }
            try {
                when (kind) {
                    ApiKeyKind.GEMINI -> verifyGemini(key)
                    ApiKeyKind.BETTER_LYRICS -> verifyBetterLyrics(key)
                    ApiKeyKind.AUDD -> verifyAudD(key)
                    ApiKeyKind.DISCOGS -> verifyDiscogs(key)
                    ApiKeyKind.LAST_FM -> verifyLastFm(key)
                    ApiKeyKind.MUSIXMATCH -> verifyMusixmatch(key)
                }
            } catch (e: Exception) {
                ApiKeyVerifyState.Warning("Check failed: ${e.message ?: "unknown error"}")
            }
        }

    private fun verifyBetterLyrics(key: String): ApiKeyVerifyState {
        val resp = NetworkClient.getString(
            url = "https://api.betterlyrics.org/qq/getLyrics?s=Dynamite&a=BTS",
            headers = mapOf("X-API-Key" to key),
        )
        if (resp.code == -1) {
            return ApiKeyVerifyState.Warning("Network error: ${resp.error ?: "unreachable"}")
        }
        val authMode = resp.headers["x-auth-mode"].orEmpty().lowercase()
        val remaining = resp.headers["x-ratelimit-remaining"].orEmpty()
        val json = runCatching { JSONObject(resp.body) }.getOrNull()
        val errMsg = json?.optString("message").orEmpty().ifBlank { json?.optString("error").orEmpty() }

        return when {
            authMode == "invalid" -> ApiKeyVerifyState.Invalid(errMsg.ifBlank { "Invalid BetterLyrics API key" })
            resp.code == 401 || resp.code == 403 -> {
                if (authMode == "cache") {
                    ApiKeyVerifyState.Invalid("Key was not accepted (fell back to cache mode)")
                } else {
                    ApiKeyVerifyState.Invalid(errMsg.ifBlank { "Invalid BetterLyrics API key" })
                }
            }
            resp.code == 429 -> ApiKeyVerifyState.Warning("Rate limited — try again shortly.")
            resp.code == 200 || (resp.code == 404 && authMode.isNotBlank() && authMode != "cache" && authMode != "invalid") -> {
                val quota = if (remaining.isNotBlank()) " · $remaining left" else ""
                ApiKeyVerifyState.Valid("Valid BetterLyrics API key$quota")
            }
            else -> ApiKeyVerifyState.Warning("Unexpected response (HTTP ${resp.code})")
        }
    }

    private fun verifyAudD(token: String): ApiKeyVerifyState {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("api_token", token)
            .build()
        val resp = NetworkClient.postBody("https://api.audd.io/", body)
        if (resp.code == -1) {
            return ApiKeyVerifyState.Warning("Network error: ${resp.error ?: "unreachable"}")
        }
        val root = runCatching { JSONObject(resp.body) }.getOrNull()
            ?: return ApiKeyVerifyState.Warning("Unexpected response (HTTP ${resp.code})")
        val status = root.optString("status").lowercase()
        if (status == "success") {
            return ApiKeyVerifyState.Valid("Valid AudD API token")
        }
        val errObj = root.optJSONObject("error")
        val errCode = errObj?.optInt("error_code", 0) ?: 0
        val errMsg = errObj?.optString("error_message").orEmpty()
        return when (errCode) {
            900 -> ApiKeyVerifyState.Invalid("Invalid or inactive AudD API token")
            901 -> ApiKeyVerifyState.Warning("Valid token, but quota/limit reached.")
            700, 500, 300 -> ApiKeyVerifyState.Valid("Valid AudD API token")
            else -> if (errMsg.isNotBlank()) {
                ApiKeyVerifyState.Invalid(errMsg.take(120))
            } else {
                ApiKeyVerifyState.Warning("Unexpected response (HTTP ${resp.code})")
            }
        }
    }

    private fun verifyDiscogs(token: String): ApiKeyVerifyState {
        val resp = NetworkClient.getString(
            url = "https://api.discogs.com/oauth/identity",
            headers = mapOf(
                "Authorization" to "Discogs token=$token",
                "User-Agent" to NetworkClient.USER_AGENT,
            ),
        )
        if (resp.code == -1) {
            return ApiKeyVerifyState.Warning("Network error: ${resp.error ?: "unreachable"}")
        }
        return when (resp.code) {
            200 -> {
                val username = runCatching { JSONObject(resp.body).optString("username") }
                    .getOrNull().orEmpty()
                if (username.isNotBlank()) {
                    ApiKeyVerifyState.Valid("Valid · @$username")
                } else {
                    ApiKeyVerifyState.Valid("Valid Discogs personal token")
                }
            }
            401, 403 -> ApiKeyVerifyState.Invalid("Invalid Discogs personal token")
            429 -> ApiKeyVerifyState.Warning("Rate limited — try again shortly.")
            else -> ApiKeyVerifyState.Warning("Unexpected response (HTTP ${resp.code})")
        }
    }

    private fun verifyLastFm(apiKey: String): ApiKeyVerifyState {
        val resp = NetworkClient.getString(
            url = "https://ws.audioscrobbler.com/2.0/?method=artist.getInfo&artist=BTS&api_key=${enc(apiKey)}&format=json",
        )
        if (resp.code == -1) {
            return ApiKeyVerifyState.Warning("Network error: ${resp.error ?: "unreachable"}")
        }
        val root = runCatching { JSONObject(resp.body) }.getOrNull()
        val errorCode = root?.optInt("error", 0) ?: 0
        val errorMsg = root?.optString("message").orEmpty()
        return when {
            errorCode == 10 -> ApiKeyVerifyState.Invalid("Invalid Last.fm API key")
            errorCode == 26 -> ApiKeyVerifyState.Invalid("Suspended Last.fm API key")
            errorCode == 29 -> ApiKeyVerifyState.Warning("Rate limited — try again shortly.")
            errorCode != 0 -> ApiKeyVerifyState.Invalid(errorMsg.ifBlank { "Error $errorCode" })
            resp.code == 200 && root?.optJSONObject("artist") != null -> {
                ApiKeyVerifyState.Valid("Valid Last.fm API key")
            }
            resp.code == 403 -> ApiKeyVerifyState.Invalid(errorMsg.ifBlank { "Invalid Last.fm API key" })
            else -> ApiKeyVerifyState.Warning("Unexpected response (HTTP ${resp.code})")
        }
    }

    private fun verifyMusixmatch(apiKey: String): ApiKeyVerifyState {
        val resp = NetworkClient.getString(
            url = "https://api.musixmatch.com/ws/1.1/track.search?q_track=Dynamite&q_artist=BTS&page_size=1&apikey=${enc(apiKey)}",
        )
        if (resp.code == -1) {
            return ApiKeyVerifyState.Warning("Network error: ${resp.error ?: "unreachable"}")
        }
        val headerCode = runCatching {
            JSONObject(resp.body)
                .optJSONObject("message")
                ?.optJSONObject("header")
                ?.optInt("status_code", -1)
        }.getOrNull() ?: -1

        return when (headerCode) {
            200 -> ApiKeyVerifyState.Valid("Valid Musixmatch API key")
            401 -> ApiKeyVerifyState.Invalid("Invalid Musixmatch API key")
            402 -> ApiKeyVerifyState.Warning("Valid key, but usage limit reached.")
            403 -> ApiKeyVerifyState.Invalid("Forbidden or insufficient plan")
            404 -> ApiKeyVerifyState.Warning("API reachable, unexpected 404")
            else -> ApiKeyVerifyState.Warning("Unexpected status (${if (headerCode > 0) headerCode else resp.code})")
        }
    }

    private fun verifyGemini(key: String): ApiKeyVerifyState {
        val payload = JSONObject()
            .put(
                "contents",
                org.json.JSONArray().put(
                    JSONObject().put(
                        "parts",
                        org.json.JSONArray().put(JSONObject().put("text", "Reply with OK")),
                    )
                ),
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("maxOutputTokens", 8)
                    .put("temperature", 0.0),
            )
            .toString()

        val mediaType = "application/json; charset=utf-8".toMediaType()
        var lastError: ApiKeyVerifyState? = null

        for (model in GEMINI_MODELS) {
            val reqBody = payload.toRequestBody(mediaType)
            val resp = NetworkClient.postBody(
                url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
                body = reqBody,
                headers = mapOf(
                    "x-goog-api-key" to key,
                    "Content-Type" to "application/json",
                ),
                client = NetworkClient.recognitionHttp,
            )
            if (resp.code == -1) {
                return ApiKeyVerifyState.Warning("Network error: ${resp.error ?: "unreachable"}")
            }
            if (resp.code == 200) {
                return ApiKeyVerifyState.Valid("Valid Gemini API key · $model")
            }
            val errObj = runCatching { JSONObject(resp.body).optJSONObject("error") }.getOrNull()
            val errMsg = errObj?.optString("message").orEmpty()
            val errStatus = errObj?.optString("status").orEmpty()
            val invalidKey = resp.code == 401 || resp.code == 403 ||
                errMsg.contains("API key", ignoreCase = true) ||
                errMsg.contains("API_KEY_INVALID", ignoreCase = true) ||
                errStatus.equals("UNAUTHENTICATED", ignoreCase = true) ||
                errStatus.equals("PERMISSION_DENIED", ignoreCase = true)
            if (invalidKey) {
                return ApiKeyVerifyState.Invalid(errMsg.ifBlank { "Invalid or unauthorized Gemini API key" }.take(140))
            }
            if (resp.code == 429) {
                return ApiKeyVerifyState.Warning("Valid key, but rate limit/quota reached.")
            }
            if (resp.code == 404) {
                lastError = ApiKeyVerifyState.Warning("Model $model unavailable (${errMsg.take(80)})")
                continue
            }
            lastError = ApiKeyVerifyState.Warning(errMsg.ifBlank { "Unexpected response (HTTP ${resp.code})" }.take(120))
        }

        return lastError ?: ApiKeyVerifyState.Warning("Could not verify Gemini key.")
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
