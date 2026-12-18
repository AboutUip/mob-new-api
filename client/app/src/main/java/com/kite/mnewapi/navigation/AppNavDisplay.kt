package com.kite.mnewapi.navigation

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.kite.mnewapi.ui.home.HomeScreen

@Composable
fun rememberAppBackStack(): NavBackStack<NavKey> = rememberNavBackStack(HomeKey)

@Composable
fun AppNavDisplay(backStack: NavBackStack<NavKey>) {
    val activity = LocalActivity.current
    NavDisplay(
        backStack = backStack,
        modifier = Modifier.fillMaxSize(),
        onBack = { backStack.popOrFinish(activity) },
        entryProvider = entryProvider {
            entry<HomeKey> {
                HomeScreen()
            }
        },
    )
}

fun NavBackStack<NavKey>.navigateTo(key: NavKey) {
    add(key)
}

fun NavBackStack<NavKey>.selectTopLevel(key: NavKey) {
    if (size == 1 && lastOrNull() == key) return
    clear()
    add(key)
}

private fun NavBackStack<NavKey>.popOrFinish(activity: Activity?) {
    if (size > 1) {
        removeLastOrNull()
    } else {
        activity?.finish()
    }
}
