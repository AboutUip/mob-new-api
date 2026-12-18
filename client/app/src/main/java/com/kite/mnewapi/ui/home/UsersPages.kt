package com.kite.mnewapi.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kite.mnewapi.session.Portal
import com.kite.mnewapi.session.RecentUse
import com.kite.mnewapi.session.SiteUser
import com.kite.mnewapi.session.clock
import com.kite.mnewapi.session.money
import com.kite.mnewapi.session.roleName
import com.kite.mnewapi.session.userStatusName
import com.kite.mnewapi.ui.component.InkButton
import com.kite.mnewapi.ui.component.InkDialog
import com.kite.mnewapi.ui.component.InkField
import com.kite.mnewapi.ui.component.InkNotice
import com.kite.mnewapi.ui.component.InkRow
import kotlinx.coroutines.delay

@Composable
fun UsersPage(portal: Portal, onBack: () -> Unit, onOpen: (SiteUser) -> Unit) {
    val focus = LocalFocusManager.current
    var draft by remember { mutableStateOf(portal.userQuery) }
    var failed by remember { mutableStateOf("") }
    LaunchedEffect(draft) {
        delay(280)
        try {
            portal.loadUsers(draft)
            failed = ""
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            failed = error.message ?: "用户没有读到"
        }
    }
    ChildColumn(onBack, ime = true) {
        Text(
            text = "用户",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "全站账号。搜索用户名、显示名、邮箱或编号。",
            color = MaterialTheme.colorScheme.outline,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(20.dp))
        InkField(
            value = draft,
            onValueChange = { draft = it },
            label = "搜索",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (portal.userTotal > portal.users.size) {
                "显示 ${portal.users.size} 人，共 ${portal.userTotal} 人"
            } else {
                "共 ${portal.userTotal} 人"
            },
            color = MaterialTheme.colorScheme.outline,
            style = MaterialTheme.typography.labelLarge,
        )
        InkNotice(failed)
        if (portal.users.isEmpty() && failed.isBlank()) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "没有匹配的用户。",
                color = MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        portal.users.forEach { user ->
            InkRow(
                title = user.displayName.ifBlank { user.username.ifBlank { "#${user.id}" } },
                supporting = listOf(
                    roleName(user.role),
                    userStatusName(user.status, user.deleted),
                    user.group,
                ).filter { it.isNotBlank() }.joinToString("    "),
                trailing = money(user.quota, portal.unit),
                icon = Icons.Outlined.Person,
                onClick = { onOpen(user) },
            )
        }
    }
}

@Composable
fun UserDetailPage(portal: Portal, userId: Long, onBack: () -> Unit) {
    var failed by remember(userId) { mutableStateOf("") }
    var askAmount by remember(userId) { mutableStateOf(false) }
    var amount by remember(userId) { mutableStateOf("") }
    var pending by remember(userId) { mutableStateOf<String?>(null) }
    LaunchedEffect(userId) {
        try {
            portal.loadUser(userId)
            failed = ""
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            failed = error.message ?: "这个用户没有读到"
        }
    }
    LaunchedEffect(pending) {
        val mode = pending ?: return@LaunchedEffect
        val value = amount.toDoubleOrNull()
        if (value == null) {
            pending = null
            return@LaunchedEffect
        }
        try {
            portal.adjustBalance(userId, value, subtract = mode == "subtract")
            askAmount = false
            amount = ""
            failed = ""
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            failed = error.message ?: "余额没有改成"
        } finally {
            if (pending == mode) pending = null
        }
    }
    BackHandler(enabled = askAmount) { askAmount = false }
    val user = portal.selectedUser?.takeIf { it.id == userId }
    ChildColumn(onBack) {
        Text(
            text = user?.displayName?.ifBlank { user.username } ?: "用户",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
        )
        if (user != null && user.username.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = user.username,
                color = MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(20.dp))
        InkButton(
            text = "调整余额",
            enabled = user != null && pending == null,
            onClick = {
                failed = ""
                askAmount = true
            },
        )
        if (!askAmount) InkNotice(failed)
        if (user == null && failed.isBlank()) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "正在读取这个用户。",
                color = MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (user != null) {
            UserFacts(user, portal.unit)
            Spacer(Modifier.height(28.dp))
            Text(
                text = "最近消耗",
                color = MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(8.dp))
            if (user.recent.isEmpty()) {
                Text(
                    text = "还没有消耗记录。",
                    color = MaterialTheme.colorScheme.outline,
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                user.recent.forEach { item -> RecentSpend(item, portal.unit) }
            }
        }
    }
    InkDialog(visible = askAmount, onDismiss = { if (pending == null) askAmount = false }) {
        val ready = amount.toDoubleOrNull()?.let { it > 0.0 } == true && pending == null
        Column(Modifier.padding(24.dp)) {
            Text(
                text = "调整余额",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "按金额增加或扣除，提交后按站点额度换算。",
                color = MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(16.dp))
            InkField(
                value = amount,
                onValueChange = { amount = it.filter { char -> char.isDigit() || char == '.' } },
                label = "金额",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            if (failed.isNotBlank()) InkNotice(failed)
            Spacer(Modifier.height(20.dp))
            InkButton(
                text = "增加",
                enabled = ready,
                onClick = { pending = "add" },
            )
            Spacer(Modifier.height(8.dp))
            InkButton(
                text = "扣除",
                enabled = ready,
                onClick = { pending = "subtract" },
            )
            TextButton(
                onClick = { askAmount = false },
                enabled = pending == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("取消", color = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}

@Composable
private fun UserFacts(user: SiteUser, unit: Double) {
    InkRow(title = "编号", supporting = user.id.toString(), icon = Icons.Outlined.Info)
    InkRow(
        title = "等级",
        supporting = roleName(user.role),
        trailing = userStatusName(user.status, user.deleted),
        icon = Icons.Outlined.Group,
    )
    InkRow(title = "分组", supporting = user.group.ifBlank { "—" }, icon = Icons.Outlined.Group)
    if (user.email.isNotBlank()) {
        InkRow(title = "邮箱", supporting = user.email, icon = Icons.Outlined.Email)
    }
    InkRow(title = "余额", supporting = money(user.quota, unit), icon = Icons.Outlined.Payments)
    InkRow(title = "已用", supporting = money(user.used, unit), icon = Icons.Outlined.Payments)
    InkRow(title = "请求", supporting = user.requests.toString(), icon = Icons.Outlined.Info)
    InkRow(title = "邀请", supporting = "${user.affCount} 人    待用 ${money(user.affQuota, unit)}    累计 ${money(user.affHistory, unit)}")
    InkRow(title = "注册", supporting = clock(user.createdAt), icon = Icons.Outlined.Schedule)
    InkRow(title = "最近登录", supporting = clock(user.lastLoginAt), icon = Icons.Outlined.Schedule)
    if (user.remark.isNotBlank()) {
        InkRow(title = "备注", supporting = user.remark, icon = Icons.Outlined.Info)
    }
}

@Composable
private fun RecentSpend(item: RecentUse, unit: Double) {
    val name = item.model.ifBlank { item.tokenName.ifBlank { "消耗" } }
    InkRow(
        title = name,
        supporting = "${clock(item.createdAt)}    ${item.useTime} 秒",
        trailing = money(item.quota, unit),
    )
}
