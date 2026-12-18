package com.kite.mnewapi.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.kite.mnewapi.navigation.AppNavDisplay
import com.kite.mnewapi.navigation.TopLevelDestination
import com.kite.mnewapi.navigation.rememberAppBackStack
import com.kite.mnewapi.navigation.selectTopLevel

@Composable
fun MNewApp() {
    val backStack = rememberAppBackStack()
    if (TopLevelDestination.entries.size > 1) {
        TopLevelScaffold(backStack) {
            AppNavDisplay(backStack)
        }
    } else {
        AppNavDisplay(backStack)
    }
}

@Composable
private fun TopLevelScaffold(
    backStack: NavBackStack<NavKey>,
    content: @Composable () -> Unit,
) {
    val currentRoot = backStack.firstOrNull()
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                item(
                    selected = currentRoot == destination.key,
                    onClick = { backStack.selectTopLevel(destination.key) },
                    icon = {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = stringResource(destination.labelRes),
                        )
                    },
                    label = { Text(stringResource(destination.labelRes)) },
                )
            }
        },
        content = content,
    )
}
