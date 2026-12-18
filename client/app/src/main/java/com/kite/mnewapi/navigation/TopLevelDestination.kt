package com.kite.mnewapi.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import com.kite.mnewapi.R

enum class TopLevelDestination(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val key: NavKey,
) {
    Home(
        labelRes = R.string.destination_home,
        icon = Icons.Outlined.Home,
        key = HomeKey,
    ),
}
