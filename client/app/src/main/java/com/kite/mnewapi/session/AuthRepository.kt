package com.kite.mnewapi.session

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface Gate {
    val message: String

    data object Home : Gate {
        override val message: String = ""
    }

    data class Address(override val message: String = "") : Gate
    data class Account(override val message: String = "") : Gate
    data class TwoFactor(override val message: String = "") : Gate
}

class AuthRepository(context: Context) {
    private val store = AccountStore(context.applicationContext)
    private val client = NewApiClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gate = Mutex()
    private var keeper: Job? = null
    private var flowToken: String = ""

    var notice by mutableStateOf("")
    var reauth by mutableStateOf<Gate?>(null)
        private set
    var signedIn by mutableStateOf(false)
        private set

    val baseUrl: String get() = store.baseUrl
    val username: String get() = store.username
    val password: String get() = store.password

    fun hasLoginMaterial(): Boolean = store.hasLoginMaterial()

    fun consumeReauth(): Gate? {
        val pending = reauth
        reauth = null
        return pending
    }

    suspend fun restore(): Gate = gate.withLock {
        if (!store.hasLoginMaterial()) return Gate.Address()
        if (store.refreshToken.isNotBlank()) {
            val refreshed = refreshLocked()
            if (refreshed is Gate.Home) return refreshed
            if (store.username.isBlank() || store.password.isBlank()) {
                return Gate.Account(messageOf(refreshed).ifBlank { "登录已失效" })
            }
        }
        if (store.username.isNotBlank() && store.password.isNotBlank()) {
            return passwordLocked(store.username, store.password)
        }
        if (store.accessStillValid()) {
            markSignedIn()
            return Gate.Home
        }
        Gate.Account("登录已失效")
    }

    suspend fun submitAddress(raw: String): Gate = gate.withLock {
        val url = normalizeBaseUrl(raw) ?: return Gate.Address("地址不正确")
        try {
            client.status(url)
            store.replaceSite(url)
            Gate.Account()
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            Gate.Address(error.message ?: "地址验证失败")
        }
    }

    suspend fun submitPassword(username: String, password: String): Gate = gate.withLock {
        val name = username.trim()
        if (name.isEmpty() || password.isEmpty()) return Gate.Account("请填写账号和密码")
        if (store.baseUrl.isBlank()) return Gate.Address("请先填写站点地址")
        store.username = name
        passwordLocked(name, password)
    }

    suspend fun submitCode(code: String): Gate = gate.withLock {
        val token = flowToken
        if (token.isBlank()) return Gate.Account("请重新登录")
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return Gate.TwoFactor("请输入验证码")
        try {
            val session = client.loginTwoFactor(store.baseUrl, token, trimmed)
            flowToken = ""
            remember(session, store.password)
            Gate.Home
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            Gate.TwoFactor(error.message ?: "验证码不正确")
        }
    }

    private suspend fun passwordLocked(username: String, password: String): Gate {
        return try {
            when (val call = client.login(store.baseUrl, username, password)) {
                is LoginCall.TwoFactor -> {
                    flowToken = call.flowToken
                    store.password = password
                    Gate.TwoFactor()
                }
                is LoginCall.Session -> {
                    remember(call.tokens, password)
                    Gate.Home
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            Gate.Account(error.message ?: "登录失败")
        }
    }

    private suspend fun refreshLocked(): Gate {
        repeat(2) { attempt ->
            try {
                val session = client.refresh(store.baseUrl, store.refreshToken, store.sessionId)
                remember(session, store.password)
                return Gate.Home
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiException) {
                when (error.code) {
                    "AUTH_REFRESH_RACE" -> if (attempt == 0) return@repeat
                    "AUTH_SESSION_MISMATCH" -> if (attempt == 0) {
                        store.sessionId = ""
                        return@repeat
                    }
                    "AUTH_UNAUTHORIZED", "AUTH_SESSION_REVOKED", "AUTH_TOKEN_EXPIRED" -> {
                        store.refreshToken = ""
                    }
                }
                return Gate.Account(authMessage(error))
            }
        }
        return Gate.Account("登录已失效")
    }

    private fun authMessage(error: ApiException): String {
        return when (error.code) {
            "AUTH_UNAUTHORIZED", "AUTH_SESSION_REVOKED", "AUTH_TOKEN_EXPIRED" -> "登录已失效"
            else -> error.message ?: "登录失败"
        }
    }

    private fun remember(session: SessionTokens, password: String) {
        if (session.username.isNotBlank()) store.username = session.username
        if (password.isNotBlank()) store.password = password
        store.saveSession(
            access = session.accessToken,
            expiresAt = session.expiresAt,
            session = session.sessionId.ifBlank { store.sessionId },
            refresh = session.refreshToken,
        )
        markSignedIn()
    }

    private fun markSignedIn() {
        signedIn = true
        if (keeper?.isActive == true) return
        keeper = scope.launch {
            while (signedIn) {
                delay(waitForRefresh())
                if (!signedIn) return@launch
                val next = gate.withLock {
                    if (!signedIn) Gate.Home else keepAlive()
                }
                if (next !is Gate.Home) {
                    signedIn = false
                    notice = next.message
                    reauth = next
                    return@launch
                }
            }
        }
    }

    private suspend fun keepAlive(): Gate {
        if (store.refreshToken.isNotBlank()) {
            val refreshed = refreshLocked()
            if (refreshed is Gate.Home) return refreshed
        }
        if (store.username.isNotBlank() && store.password.isNotBlank()) {
            return passwordLocked(store.username, store.password)
        }
        store.clearSession()
        return Gate.Account("登录已失效")
    }

    private fun waitForRefresh(): Long {
        val expiresAt = store.accessExpiresAt
        if (expiresAt <= 0L) return 20_000L
        val refreshAt = expiresAt * 1000 - 60_000L
        return (refreshAt - System.currentTimeMillis()).coerceAtLeast(20_000L)
    }

    private fun messageOf(gate: Gate): String = gate.message
}
