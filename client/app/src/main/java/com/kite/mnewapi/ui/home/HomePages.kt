package com.kite.mnewapi.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.kite.mnewapi.session.Dashboard
import com.kite.mnewapi.session.ModelUse
import com.kite.mnewapi.session.Portal
import com.kite.mnewapi.session.RecentUse
import com.kite.mnewapi.session.TaskFilter
import com.kite.mnewapi.session.TaskItem
import com.kite.mnewapi.session.clock
import com.kite.mnewapi.session.money
import com.kite.mnewapi.session.roleName
import com.kite.mnewapi.session.taskStatusName
import com.kite.mnewapi.ui.component.CollapsingMark
import com.kite.mnewapi.ui.component.InkBars
import com.kite.mnewapi.ui.component.InkNotice
import com.kite.mnewapi.ui.component.InkRow
import com.kite.mnewapi.ui.component.InkSegments
import com.kite.mnewapi.ui.component.InkStatGrid

private val BottomSpace = 128.dp

@Composable
private fun keptScroll(portal: Portal, page: Int): ScrollState {
    val scroll = rememberScrollState(portal.scrollAt(page))
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.value }.collect { portal.keepScroll(page, it) }
    }
    return scroll
}

@Composable
fun DashboardPage(portal: Portal) {
    var failed by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            portal.loadDashboard()
            failed = ""
        } catch (error: Exception) {
            failed = error.message ?: "仪表盘没有读到"
        }
    }
    val scroll = keptScroll(portal, 0)
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val collapse = (scroll.value / threshold).coerceIn(0f, 1f)
    val dash = portal.dashboard
    val name = dash?.name?.ifBlank { "MNewAPI" } ?: "MNewAPI"
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(168.dp))
            InkNotice(failed)
            if (dash != null) {
                DashboardBody(dash)
            }
            Spacer(Modifier.height(BottomSpace))
        }
        CollapsingMark(collapse = collapse, name = name)
    }
}

@Composable
private fun DashboardBody(dash: Dashboard) {
    InkStatGrid(
        listOf(
            "余额" to money(dash.quota, dash.unit),
            "已用" to money(dash.used, dash.unit),
            "请求" to dash.requests.toString(),
            "今日" to money(dash.todayQuota, dash.unit),
            "近7日" to money(dash.weekQuota, dash.unit),
            "密钥" to dash.keyCount.toString(),
        ),
    )
    Spacer(Modifier.height(12.dp))
    InkStatGrid(
        listOf(
            "任务" to dash.taskTotal.toString(),
            "进行中" to dash.taskRunning.toString(),
            "排队" to dash.taskQueued.toString(),
        ),
    )
    Spacer(Modifier.height(12.dp))
    Text(
        text = "${dash.rpm} 次/分    ${dash.tpm} token/分    两周 ${dash.callCount} 次 / ${dash.tokenUsed} token",
        color = MaterialTheme.colorScheme.outline,
        style = MaterialTheme.typography.bodyMedium,
    )
    Spacer(Modifier.height(28.dp))
    SectionTitle("近两周")
    if (dash.bars.isEmpty()) {
        Quiet("这段时间还没有用量。")
    } else {
        InkBars(dash.bars.map { it.quota.toFloat() })
    }
    Spacer(Modifier.height(28.dp))
    SectionTitle("模型")
    if (dash.models.isEmpty()) {
        Quiet("还没有模型用量。")
    } else {
        dash.models.forEach { model -> ModelLine(model, dash.unit) }
    }
    Spacer(Modifier.height(28.dp))
    SectionTitle("最近消耗")
    if (dash.recent.isEmpty()) {
        Quiet("还没有消耗记录。")
    } else {
        dash.recent.forEach { item -> RecentLine(item, dash.unit) }
    }
    Spacer(Modifier.height(28.dp))
    SectionTitle("邀请")
    InkStatGrid(
        listOf(
            "人数" to dash.affCount.toString(),
            "待用" to money(dash.affQuota, dash.unit),
            "累计" to money(dash.affHistory, dash.unit),
        ),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.outline,
        style = MaterialTheme.typography.labelLarge,
    )
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Quiet(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.outline,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun ModelLine(model: ModelUse, unit: Double) {
    InkRow(
        title = model.name,
        supporting = "${model.count} 次    ${model.tokens} token",
        trailing = money(model.quota, unit),
    )
}

@Composable
private fun RecentLine(item: RecentUse, unit: Double) {
    val name = item.model.ifBlank { item.tokenName.ifBlank { "消耗" } }
    InkRow(
        title = name,
        supporting = "${clock(item.createdAt)}    输入 ${item.prompt}    输出 ${item.completion}    ${item.useTime} 秒",
        trailing = money(item.quota, unit),
    )
}

@Composable
fun TasksPage(portal: Portal, onOpen: (TaskItem) -> Unit) {
    LaunchedEffect(portal.filter) {
        try {
            portal.loadTasks(portal.filter)
            portal.notice = ""
        } catch (error: Exception) {
            portal.notice = error.message ?: "任务没有读到"
        }
    }
    val scroll = keptScroll(portal, 1)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(scroll)
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(16.dp))
            InkSegments(
                labels = TaskFilter.entries.map { it.label },
                selected = TaskFilter.entries.indexOf(portal.filter).coerceAtLeast(0),
                onSelect = { index -> portal.showTasks(TaskFilter.entries[index]) },
            )
            InkNotice(portal.notice)
            if (portal.tasks.isEmpty() && portal.notice.isBlank()) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "没有任务。",
                    color = MaterialTheme.colorScheme.outline,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            portal.tasks.forEach { task ->
                InkRow(
                    title = task.model.ifBlank { task.action.ifBlank { task.taskId } },
                    supporting = buildString {
                        if (task.username.isNotBlank()) {
                            append(task.username)
                            append("    ")
                        }
                        append(taskStatusName(task.status))
                        append("    ")
                        append(task.progress.ifBlank { "—" })
                        append("    ")
                        append(clock(task.submitTime))
                    },
                    trailing = task.platform,
                    icon = Icons.Outlined.SmartDisplay,
                    onClick = { onOpen(task) },
                )
            }
            Spacer(Modifier.height(BottomSpace))
    }
}

@Composable
fun FeaturesPage(portal: Portal, onOpenCodes: () -> Unit, onOpenUsers: () -> Unit) {
    val scroll = keptScroll(portal, 2)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(scroll)
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        InkRow(
            title = "兑换码",
            supporting = "查看已经生成的码，或按金额新建一个。",
            icon = Icons.Outlined.QrCode2,
            onClick = onOpenCodes,
        )
        InkRow(
            title = "用户",
            supporting = "搜索全站用户，查看资料，增加或扣除余额。",
            icon = Icons.Outlined.Group,
            onClick = onOpenUsers,
        )
        Spacer(Modifier.height(BottomSpace))
    }
}

@Composable
fun ProfilePage(
    portal: Portal,
    onOpenKeys: () -> Unit,
    onOpenWallet: () -> Unit,
) {
    val scroll = keptScroll(portal, 3)
    val dash = portal.dashboard
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(scroll)
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(20.dp))
            if (dash != null) {
                Text(
                    text = roleName(dash.role),
                    color = MaterialTheme.colorScheme.outline,
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = dash.username.ifBlank { "—" },
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (dash.email.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = dash.email,
                        color = MaterialTheme.colorScheme.outline,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (dash.group.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = dash.group,
                        color = MaterialTheme.colorScheme.outline,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
        InkRow(
            title = "API 密钥",
            supporting = "查看令牌和额度。",
            icon = Icons.Outlined.Key,
            onClick = onOpenKeys,
        )
        InkRow(
            title = "钱包",
            supporting = "余额和已用额度。",
            icon = Icons.Outlined.AccountBalanceWallet,
            onClick = onOpenWallet,
        )
        Spacer(Modifier.height(BottomSpace))
    }
}
