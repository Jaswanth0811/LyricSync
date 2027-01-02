package com.shazam.clone.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.util.concurrent.TimeUnit

object NetworkClient {
    const val USER_AGENT = "LyricSync/1.0.5.1 (https://github.com/Jaswanth0811/LyricSync; android)"

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    val recognitionHttp: OkHttpClient = http.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    val geminiHttp: OkHttpClient = http.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun getString(
        url: String,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient = http,
    ): HttpResult {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
        headers.forEach { (k, v) -> builder.header(k, v) }
        return try {
            client.newCall(builder.build()).execute().use { resp ->
                val respHeaders = mutableMapOf<String, String>()
                for (i in 0 until resp.headers.size) {
                    respHeaders[resp.headers.name(i).lowercase()] = resp.headers.value(i)
                }
                HttpResult(
                    code = resp.code,
                    body = resp.body?.string().orEmpty(),
                    success = resp.isSuccessful,
                    headers = respHeaders,
                )
            }
        } catch (e: Exception) {
            HttpResult(code = -1, body = "", success = false, error = e.message)
        }
    }

    fun postBody(
        url: String,
        body: RequestBody,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient = http,
    ): HttpResult {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .post(body)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return try {
            client.newCall(builder.build()).execute().use { resp ->
                val respHeaders = mutableMapOf<String, String>()
                for (i in 0 until resp.headers.size) {
                    respHeaders[resp.headers.name(i).lowercase()] = resp.headers.value(i)
                }
                HttpResult(
                    code = resp.code,
                    body = resp.body?.string().orEmpty(),
                    success = resp.isSuccessful,
                    headers = respHeaders,
                )
            }
        } catch (e: Exception) {
            HttpResult(code = -1, body = "", success = false, error = e.message)
        }
    }
}

data class HttpResult(
    val code: Int,
    val body: String,
    val success: Boolean,
    val error: String? = null,
    val headers: Map<String, String> = emptyMap(),
)
