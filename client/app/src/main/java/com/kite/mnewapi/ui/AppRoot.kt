package com.kite.mnewapi.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.kite.mnewapi.MNewApplication
import com.kite.mnewapi.session.AuthRepository
import com.kite.mnewapi.session.Gate
import com.kite.mnewapi.ui.home.HomeShell
import com.kite.mnewapi.ui.home.KeysPage
import com.kite.mnewapi.ui.home.RedemptionPage
import com.kite.mnewapi.ui.home.TaskDetailPage
import com.kite.mnewapi.ui.home.UserDetailPage
import com.kite.mnewapi.ui.home.UsersPage
import com.kite.mnewapi.ui.home.WalletPage
import com.kite.mnewapi.ui.login.AccountScreen
import com.kite.mnewapi.ui.login.AddressScreen
import com.kite.mnewapi.ui.login.TwoFactorScreen
import com.kite.mnewapi.ui.motion.PaperLoadScope
import com.kite.mnewapi.ui.motion.PaperNavigation
import com.kite.mnewapi.ui.motion.PaperTransition
import com.kite.mnewapi.ui.motion.rememberPaperTransition
import com.kite.mnewapi.ui.splash.OpeningSplash
import kotlin.coroutines.cancellation.CancellationException

sealed interface AppPage {
    data object Opening : AppPage
    data object Address : AppPage
    data object Account : AppPage
    data object TwoFactor : AppPage
    data object Home : AppPage
    data class TaskDetail(val taskId: String) : AppPage
    data object Redemption : AppPage
    data object ApiKeys : AppPage
    data object Wallet : AppPage
    data object Users : AppPage
    data class UserDetail(val userId: Long) : AppPage
}

val LocalPaperNavigation = staticCompositionLocalOf<PaperNavigation<AppPage>> {
    error("PaperNavigation is not available")
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as MNewApplication
    val auth = app.auth
    val portal = app.portal
    var route by rememberSaveable { mutableStateOf(ROUTE_OPENING) }
    val transition = rememberPaperTransition(initial = pageOf(route))
    val activity = context as Activity
    var openingHandled by rememberSaveable { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }

    fun enterAfterOpening() {
        if (started) return
        started = true
        openingHandled = true
        if (auth.hasLoginMaterial()) {
            transition.go(AppPage.Home, record = false, load = {
                follow(auth) { auth.restore() }
            })
        } else {
            transition.go(AppPage.Address, record = false)
        }
    }

    fun stepBack(fallback: AppPage?) {
        if (transition.back()) return
        if (fallback != null) {
            transition.go(fallback, record = false)
        } else {
            activity.finish()
        }
    }

    CompositionLocalProvider(LocalPaperNavigation provides transition) {
        LaunchedEffect(transition.page) {
            route = routeOf(transition.page)
        }
        LaunchedEffect(Unit) {
            when {
                transition.page == AppPage.Opening && openingHandled -> enterAfterOpening()
                transition.page == AppPage.Home && !auth.signedIn && auth.hasLoginMaterial() -> {
                    transition.go(AppPage.Home, record = false, load = {
                        follow(auth) { auth.restore() }
                    })
                }
                transition.page == AppPage.Home && !auth.signedIn -> {
                    transition.go(AppPage.Address, record = false)
                }
            }
        }
        LaunchedEffect(auth) {
            snapshotFlow { auth.reauth }.collect {
                val gate = auth.consumeReauth() ?: return@collect
                transition.go(gate.toPage(), record = false)
            }
        }
        BackHandler { stepBack(fallbackFor(transition.page)) }
        PaperTransition(state = transition) { page ->
            when (page) {
                AppPage.Opening -> OpeningSplash(
                    autoAdvance = !openingHandled,
                    onAdvance = ::enterAfterOpening,
                )
                AppPage.Address -> AddressScreen(
                    initialUrl = auth.baseUrl,
                    notice = auth.notice,
                    onNoticeClear = { auth.notice = "" },
                    onSubmit = { url ->
                        auth.notice = ""
                        transition.go(AppPage.Account, load = {
                            follow(auth) { auth.submitAddress(url) }
                        })
                    },
                )
                AppPage.Account -> AccountScreen(
                    initialUsername = auth.username,
                    initialPassword = auth.password,
                    site = auth.baseUrl,
                    notice = auth.notice,
                    onNoticeClear = { auth.notice = "" },
                    onBack = { stepBack(AppPage.Address) },
                    onChangeSite = {
                        auth.notice = ""
                        transition.go(AppPage.Address)
                    },
                    onSubmit = { username, password ->
                        auth.notice = ""
                        transition.go(
                            page = AppPage.Home,
                            clearHistoryOnArrival = true,
                            load = { follow(auth) { auth.submitPassword(username, password) } },
                        )
                    },
                )
                AppPage.TwoFactor -> TwoFactorScreen(
                    notice = auth.notice,
                    onNoticeClear = { auth.notice = "" },
                    onBack = { stepBack(AppPage.Account) },
                    onSubmit = { code ->
                        auth.notice = ""
                        transition.go(
                            page = AppPage.Home,
                            clearHistoryOnArrival = true,
                            load = { follow(auth) { auth.submitCode(code) } },
                        )
                    },
                )
                AppPage.Home -> HomeShell(
                    portal = portal,
                    onOpenTask = { task ->
                        portal.select(task)
                        transition.go(AppPage.TaskDetail(task.taskId))
                    },
                    onOpenCodes = {
                        transition.go(AppPage.Redemption, load = {
                            followQuiet { portal.loadCodes() }
                        })
                    },
                    onOpenUsers = {
                        portal.openUserDirectory()
                        transition.go(AppPage.Users, load = {
                            followQuiet { portal.loadUsers("") }
                        })
                    },
                    onOpenKeys = {
                        transition.go(AppPage.ApiKeys, load = {
                            followQuiet { portal.loadKeys() }
                        })
                    },
                    onOpenWallet = {
                        transition.go(AppPage.Wallet, load = {
                            followQuiet {
                                if (portal.dashboard == null) portal.loadDashboard()
                            }
                        })
                    },
                )
                is AppPage.TaskDetail -> TaskDetailPage(portal, onBack = { stepBack(AppPage.Home) })
                AppPage.Redemption -> RedemptionPage(portal, onBack = { stepBack(AppPage.Home) })
                AppPage.ApiKeys -> KeysPage(portal, onBack = { stepBack(AppPage.Home) })
                AppPage.Wallet -> WalletPage(portal, onBack = { stepBack(AppPage.Home) })
                AppPage.Users -> UsersPage(
                    portal = portal,
                    onBack = { stepBack(AppPage.Home) },
                    onOpen = { user ->
                        portal.selectUser(user)
                        transition.go(AppPage.UserDetail(user.id), load = {
                            followQuiet { portal.loadUser(user.id) }
                        })
                    },
                )
                is AppPage.UserDetail -> UserDetailPage(
                    portal = portal,
                    userId = page.userId,
                    onBack = { stepBack(AppPage.Users) },
                )
            }
        }
    }
}

private fun fallbackFor(page: AppPage): AppPage? {
    return when (page) {
        AppPage.Account -> AppPage.Address
        AppPage.TwoFactor -> AppPage.Account
        AppPage.Redemption, AppPage.ApiKeys, AppPage.Wallet, AppPage.Users -> AppPage.Home
        is AppPage.TaskDetail -> AppPage.Home
        is AppPage.UserDetail -> AppPage.Users
        AppPage.Address, AppPage.Opening, AppPage.Home -> null
    }
}

private fun Gate.toPage(): AppPage {
    return when (this) {
        Gate.Home -> AppPage.Home
        is Gate.Address -> AppPage.Address
        is Gate.Account -> AppPage.Account
        is Gate.TwoFactor -> AppPage.TwoFactor
    }
}

private fun pageOf(route: String): AppPage {
    return when (route) {
        ROUTE_ADDRESS -> AppPage.Address
        ROUTE_ACCOUNT -> AppPage.Account
        ROUTE_TWO_FACTOR -> AppPage.TwoFactor
        ROUTE_HOME -> AppPage.Home
        ROUTE_CODES -> AppPage.Redemption
        ROUTE_KEYS -> AppPage.ApiKeys
        ROUTE_WALLET -> AppPage.Wallet
        ROUTE_USERS -> AppPage.Users
        else -> userPage(route) ?: AppPage.Opening
    }
}

private fun routeOf(page: AppPage): String {
    return when (page) {
        AppPage.Opening -> ROUTE_OPENING
        AppPage.Address -> ROUTE_ADDRESS
        AppPage.Account -> ROUTE_ACCOUNT
        AppPage.TwoFactor -> ROUTE_TWO_FACTOR
        AppPage.Home -> ROUTE_HOME
        is AppPage.TaskDetail -> ROUTE_HOME
        AppPage.Redemption -> ROUTE_CODES
        AppPage.ApiKeys -> ROUTE_KEYS
        AppPage.Wallet -> ROUTE_WALLET
        AppPage.Users -> ROUTE_USERS
        is AppPage.UserDetail -> "$ROUTE_USER${page.userId}"
    }
}

private fun userPage(route: String): AppPage? {
    if (!route.startsWith(ROUTE_USER)) return null
    val id = route.removePrefix(ROUTE_USER).toLongOrNull() ?: return null
    return AppPage.UserDetail(id)
}

private suspend fun PaperLoadScope<AppPage>.follow(
    auth: AuthRepository,
    block: suspend () -> Gate,
) {
    val gate = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Gate.Account(error.message ?: "登录失败")
    }
    auth.notice = gate.message
    if (gate !is Gate.Home) redirect(gate.toPage())
}

private const val ROUTE_OPENING = "opening"
private const val ROUTE_ADDRESS = "address"
private const val ROUTE_ACCOUNT = "account"
private const val ROUTE_TWO_FACTOR = "twofactor"
private const val ROUTE_HOME = "home"
private const val ROUTE_CODES = "codes"
private const val ROUTE_KEYS = "keys"
private const val ROUTE_WALLET = "wallet"
private const val ROUTE_USERS = "users"
private const val ROUTE_USER = "user:"

private suspend fun PaperLoadScope<AppPage>.followQuiet(block: suspend () -> Unit) {
    try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
    }
}
