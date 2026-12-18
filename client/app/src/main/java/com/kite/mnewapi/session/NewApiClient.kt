package com.kite.mnewapi.session

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

internal class ApiException(
    message: String,
    val code: String = "",
) : Exception(message)

internal data class SiteInfo(
    val passwordLoginEnabled: Boolean,
    val turnstileRequired: Boolean,
)

internal data class SessionTokens(
    val accessToken: String,
    val expiresAt: Long,
    val sessionId: String,
    val refreshToken: String?,
    val username: String,
)

internal sealed interface LoginCall {
    data class Session(val tokens: SessionTokens) : LoginCall
    data class TwoFactor(val flowToken: String) : LoginCall
}

internal class NewApiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun status(baseUrl: String): SiteInfo = withContext(Dispatchers.IO) {
        val raw = call(baseUrl, "GET", "/api/status")
        val data = succeed(raw).asObject()
            ?: throw ApiException("这不是 new-api 站点")
        val known = data.containsKey("version") ||
            data.containsKey("password_login_enabled") ||
            data.containsKey("system_name")
        if (!known) throw ApiException("这不是 new-api 站点")
        val passwordEnabled = data["password_login_enabled"].bool() ?: true
        val turnstile = data["turnstile_check"].bool() == true
        if (!passwordEnabled) throw ApiException("这个站点没有打开密码登录")
        if (turnstile) throw ApiException("这个站点要求人机验证，暂时不能在这里登录")
        SiteInfo(passwordLoginEnabled = true, turnstileRequired = false)
    }

    suspend fun login(baseUrl: String, username: String, password: String): LoginCall =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("username", username)
                put("password", password)
            }.toString()
            val raw = call(baseUrl, "POST", "/api/user/login", body)
            parseLogin(raw, username)
        }

    suspend fun loginTwoFactor(baseUrl: String, flowToken: String, code: String): SessionTokens =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("flow_token", flowToken)
                put("code", code)
            }.toString()
            val raw = call(baseUrl, "POST", "/api/user/login/2fa", body)
            when (val parsed = parseLogin(raw, "")) {
                is LoginCall.Session -> parsed.tokens
                is LoginCall.TwoFactor -> throw ApiException("验证码还没有完成")
            }
        }

    suspend fun getData(baseUrl: String, token: String, path: String): JsonElement? =
        withContext(Dispatchers.IO) {
            succeed(call(baseUrl, "GET", path, bearer = token))
        }

    suspend fun postData(baseUrl: String, token: String, path: String, body: String): JsonElement? =
        withContext(Dispatchers.IO) {
            succeed(call(baseUrl, "POST", path, body = body, bearer = token))
        }

    suspend fun refresh(baseUrl: String, refreshToken: String, sessionId: String): SessionTokens =
        withContext(Dispatchers.IO) {
            val raw = call(
                baseUrl = baseUrl,
                method = "POST",
                path = "/api/user/auth/refresh",
                refreshToken = refreshToken,
                sessionId = sessionId,
            )
            when (val parsed = parseLogin(raw, "")) {
                is LoginCall.Session -> parsed.tokens
                is LoginCall.TwoFactor -> throw ApiException("登录已失效")
            }
        }

    private fun parseLogin(raw: RawResponse, fallbackUsername: String): LoginCall {
        val data = succeed(raw).asObject() ?: throw ApiException("登录响应无法识别")
        if (data["require_2fa"].bool() == true) {
            val flow = data["flow_token"].text()
            if (flow.isNullOrBlank()) throw ApiException("没有收到两步验证令牌")
            return LoginCall.TwoFactor(flow)
        }
        val access = data["access_token"].text().orEmpty()
        if (access.isBlank()) throw ApiException("没有收到登录令牌")
        val session = data["session"].asObject()
        val user = data["user"].asObject()
        return LoginCall.Session(
            SessionTokens(
                accessToken = access,
                expiresAt = data["access_expires_at"].long() ?: 0L,
                sessionId = session?.get("sid").text().orEmpty(),
                refreshToken = refreshCookie(raw.cookies),
                username = user?.get("username").text().orEmpty().ifBlank { fallbackUsername },
            ),
        )
    }

    private fun succeed(raw: RawResponse): JsonElement? {
        val envelope = try {
            json.decodeFromString<ApiEnvelope>(raw.body)
        } catch (_: Exception) {
            throw ApiException(
                if (raw.code in 200..299) "站点响应无法识别" else "站点没有按预期响应",
            )
        }
        if (!envelope.success) {
            throw ApiException(envelope.message.ifBlank { "请求失败" }, envelope.code)
        }
        return envelope.data
    }

    private fun call(
        baseUrl: String,
        method: String,
        path: String,
        body: String? = null,
        refreshToken: String? = null,
        sessionId: String = "",
        bearer: String? = null,
    ): RawResponse {
        val builder = Request.Builder()
            .url(baseUrl.trimEnd('/') + path)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
        if (!bearer.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearer")
        }
        if (refreshToken != null) {
            builder.header("Cookie", "new_api_refresh=$refreshToken")
            builder.header("Origin", originOf(baseUrl))
            if (sessionId.isNotBlank()) builder.header("X-Auth-Session", sessionId)
        }
        val requestBody = body?.toRequestBody(JSON)
        builder.method(method, if (method == "GET") null else requestBody ?: ByteArray(0).toRequestBody(null))
        return try {
            http.newCall(builder.build()).execute().use { response ->
                RawResponse(
                    code = response.code,
                    body = response.body?.string().orEmpty(),
                    cookies = response.headers("Set-Cookie"),
                )
            }
        } catch (_: IOException) {
            throw ApiException("无法连接站点")
        }
    }

    private fun refreshCookie(headers: List<String>): String? {
        for (header in headers) {
            val first = header.substringBefore(';').trim()
            val eq = first.indexOf('=')
            if (eq <= 0) continue
            if (first.substring(0, eq).trim() != COOKIE) continue
            val value = first.substring(eq + 1).trim()
            if (value.isNotBlank()) return value
        }
        return null
    }

    private fun JsonElement?.asObject(): JsonObject? = this as? JsonObject

    private fun JsonElement?.bool(): Boolean? {
        val primitive = this as? JsonPrimitive ?: return null
        return primitive.booleanOrNull
    }

    private fun JsonElement?.text(): String? {
        val primitive = this as? JsonPrimitive ?: return null
        return primitive.contentOrNull
    }

    private fun JsonElement?.long(): Long? {
        val primitive = this as? JsonPrimitive ?: return null
        return primitive.longOrNull ?: primitive.contentOrNull?.toLongOrNull()
    }

    private data class RawResponse(
        val code: Int,
        val body: String,
        val cookies: List<String>,
    )

    @Serializable
    private data class ApiEnvelope(
        val success: Boolean = false,
        val message: String = "",
        val code: String = "",
        val data: JsonElement? = null,
    )

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        const val USER_AGENT = "MNewAPI/1.0"
        const val COOKIE = "new_api_refresh"
    }
}
