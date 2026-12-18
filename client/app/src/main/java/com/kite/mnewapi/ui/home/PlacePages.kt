package com.kite.mnewapi.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.QrCode2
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kite.mnewapi.session.Portal
import com.kite.mnewapi.session.TaskItem
import com.kite.mnewapi.session.clock
import com.kite.mnewapi.session.codeStatusName
import com.kite.mnewapi.session.keyStatusName
import com.kite.mnewapi.session.money
import com.kite.mnewapi.session.taskStatusName
import com.kite.mnewapi.ui.component.InkBack
import com.kite.mnewapi.ui.component.InkButton
import com.kite.mnewapi.ui.component.InkDialog
import com.kite.mnewapi.ui.component.InkField
import com.kite.mnewapi.ui.component.InkNotice
import com.kite.mnewapi.ui.component.InkPage
import com.kite.mnewapi.ui.component.InkRow
import com.kite.mnewapi.ui.component.StatBlock

@Composable
fun TaskDetailPage(portal: Portal, onBack: () -> Unit) {
    val task = portal.selected
    var preview by remember(task?.taskId) { mutableStateOf(task?.videoUrl.orEmpty()) }
    var failed by remember(task?.taskId) { mutableStateOf("") }
    LaunchedEffect(task?.taskId, task?.status) {
        if (task == null || task.status != "SUCCESS" || preview.isNotBlank()) return@LaunchedEffect
        try {
            preview = portal.previewUrl(task.taskId)
        } catch (error: Exception) {
            failed = error.message ?: "预览地址没有拿到"
        }
    }
    if (task == null) {
        ChildColumn(onBack) {
            Text(
                text = "这条任务已经不在列表里。",
                color = MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }
    DetailColumn(task, preview, failed, onBack)
}

@Composable
private fun DetailColumn(
    task: TaskItem,
    preview: String,
    failed: String,
    onBack: () -> Unit,
) {
    ChildColumn(onBack) {
        Text(
            text = task.model.ifBlank { task.taskId },
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = task.taskId,
            color = MaterialTheme.colorScheme.outline,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(24.dp))
        if (task.username.isNotBlank()) {
            InkRow(title = "用户", supporting = task.username, icon = Icons.Outlined.Person)
        }
        InkRow(title = "状态", supporting = taskStatusName(task.status), trailing = task.progress, icon = Icons.Outlined.Info)
        InkRow(title = "平台", supporting = task.platform.ifBlank { "—" }, icon = Icons.Outlined.Hub)
        InkRow(title = "动作", supporting = task.action.ifBlank { "—" }, icon = Icons.Outlined.PlayArrow)
        InkRow(title = "额度", supporting = task.quota.toString(), icon = Icons.Outlined.Payments)
        InkRow(title = "提交", supporting = clock(task.submitTime), icon = Icons.Outlined.Schedule)
        InkRow(title = "开始", supporting = clock(task.startTime), icon = Icons.Outlined.Schedule)
        InkRow(title = "完成", supporting = clock(task.finishTime), icon = Icons.Outlined.Schedule)
        if (task.failReason.isNotBlank()) {
            InkRow(title = "失败原因", supporting = task.failReason, icon = Icons.Outlined.ErrorOutline)
        }
        if (preview.isNotBlank()) {
            InkRow(title = "预览", supporting = preview, icon = Icons.Outlined.Link)
        }
        InkNotice(failed)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun RedemptionPage(portal: Portal, onBack: () -> Unit) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf("") }
    var askAmount by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var created by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            if (portal.unit <= 0.0) portal.loadDashboard()
            portal.loadCodes()
            failed = ""
        } catch (error: Exception) {
            failed = error.message ?: "兑换码没有读到"
        }
    }
    BackHandler(enabled = askAmount || created.isNotBlank()) {
        askAmount = false
        created = ""
    }
    ChildColumn(onBack) {
        Text(
            text = "兑换码",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "金额按站点额度单位换算，一次生成一个。",
            color = MaterialTheme.colorScheme.outline,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(20.dp))
        InkButton(text = "新建", enabled = true, onClick = { askAmount = true })
        InkNotice(failed)
        Spacer(Modifier.height(8.dp))
        portal.codes.forEach { code ->
            InkRow(
                title = code.name.ifBlank { code.key },
                supporting = "${codeStatusName(code.status)}  ${clock(code.createdTime)}  ${code.key}",
                trailing = money(code.quota, portal.unit),
                icon = Icons.Outlined.QrCode2,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
    InkDialog(visible = askAmount, onDismiss = { askAmount = false }) {
        Column(Modifier.padding(24.dp)) {
            Text(
                text = "新建兑换码",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(16.dp))
            InkField(
                value = amount,
                onValueChange = { amount = it.filter { char -> char.isDigit() || char == '.' } },
                label = "金额",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = { askAmount = false },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("取消", color = MaterialTheme.colorScheme.onBackground)
                }
                InkButton(
                    text = "创建",
                    enabled = amount.toDoubleOrNull()?.let { it > 0.0 } == true,
                    onClick = {
                        val value = amount.toDoubleOrNull() ?: return@InkButton
                        askAmount = false
                        amount = value.toString()
                        created = "…"
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    CreateWatcher(
        portal = portal,
        pending = created == "…",
        amount = amount,
        onDone = { key, error ->
            if (error != null) {
                failed = error
                created = ""
            } else {
                copyText(context, key)
                created = key
            }
        },
    )
    InkDialog(visible = created.isNotBlank() && created != "…", onDismiss = { created = "" }) {
        Column(Modifier.padding(24.dp)) {
            Text(
                text = "兑换码",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = created,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = { created = "" },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("取消", color = MaterialTheme.colorScheme.onBackground)
                }
                InkButton(
                    text = "复制",
                    enabled = true,
                    onClick = { copyText(context, created) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CreateWatcher(
    portal: Portal,
    pending: Boolean,
    amount: String,
    onDone: (String, String?) -> Unit,
) {
    LaunchedEffect(pending, amount) {
        if (!pending) return@LaunchedEffect
        val value = amount.toDoubleOrNull() ?: return@LaunchedEffect
        try {
            val key = portal.createCode(value)
            onDone(key, null)
        } catch (error: Exception) {
            onDone("", error.message ?: "没有创建成功")
        }
    }
}

@Composable
fun KeysPage(portal: Portal, onBack: () -> Unit) {
    var failed by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            portal.loadKeys()
            failed = ""
        } catch (error: Exception) {
            failed = error.message ?: "密钥没有读到"
        }
    }
    ChildColumn(onBack) {
        Text(
            text = "API 密钥",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
        )
        InkNotice(failed)
        portal.keys.forEach { key ->
            val remain = if (key.unlimited) "不限" else key.remain.toString()
            InkRow(
                title = key.name.ifBlank { "未命名" },
                supporting = "${keyStatusName(key.status)}  剩余 $remain  已用 ${key.used}\n${key.key}",
                icon = Icons.Outlined.Key,
            )
        }
        if (portal.keys.isEmpty() && failed.isBlank()) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "还没有密钥。",
                color = MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
fun WalletPage(portal: Portal, onBack: () -> Unit) {
    var failed by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            if (portal.dashboard == null) portal.loadDashboard()
            failed = ""
        } catch (error: Exception) {
            failed = error.message ?: "钱包没有读到"
        }
    }
    val dash = portal.dashboard
    ChildColumn(onBack) {
        Text(
            text = "钱包",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(24.dp))
        InkNotice(failed)
        if (dash != null) {
            StatBlock("余额", money(dash.quota, dash.unit))
            Spacer(Modifier.height(20.dp))
            StatBlock("已用", money(dash.used, dash.unit))
            Spacer(Modifier.height(20.dp))
            StatBlock("请求", dash.requests.toString())
        }
    }
}

@Composable
internal fun ChildColumn(
    onBack: () -> Unit,
    ime: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .then(if (ime) Modifier.imePadding() else Modifier)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        InkBack(onBack)
        Spacer(Modifier.height(12.dp))
        content()
        Spacer(Modifier.height(24.dp))
    }
}

private fun copyText(context: Context, value: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("redemption", value))
}
