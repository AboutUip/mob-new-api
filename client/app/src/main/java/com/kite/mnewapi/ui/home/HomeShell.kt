package com.kite.mnewapi.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kite.mnewapi.session.Portal
import com.kite.mnewapi.session.TaskItem
import com.kite.mnewapi.ui.component.FloatingNav
import kotlinx.coroutines.launch

private val Tabs = listOf(
    Icons.Outlined.SpaceDashboard to "仪表盘",
    Icons.AutoMirrored.Outlined.Assignment to "任务",
    Icons.Outlined.Widgets to "功能",
    Icons.Outlined.Person to "个人",
)

@Composable
fun HomeShell(
    portal: Portal,
    onOpenTask: (TaskItem) -> Unit,
    onOpenCodes: () -> Unit,
    onOpenUsers: () -> Unit,
    onOpenKeys: () -> Unit,
    onOpenWallet: () -> Unit,
) {
    val pager = rememberPagerState(
        initialPage = portal.homeTab,
        pageCount = { Tabs.size },
    )
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { portal.homeTab = it }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                0 -> DashboardPage(portal)
                1 -> TasksPage(portal, onOpenTask)
                2 -> FeaturesPage(portal, onOpenCodes, onOpenUsers)
                else -> ProfilePage(portal, onOpenKeys, onOpenWallet)
            }
        }
        FloatingNav(
            items = Tabs,
            selected = pager.currentPage,
            onSelect = { index ->
                scope.launch { pager.animateScrollToPage(index) }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        )
    }
}
