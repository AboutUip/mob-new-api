package com.kite.mnewapi.session

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

enum class TaskFilter(val statuses: List<String>, val label: String) {
    All(emptyList(), "全部"),
    Running(listOf("IN_PROGRESS"), "进行中"),
    Queued(listOf("QUEUED", "SUBMITTED", "NOT_START", "RETRY_PENDING"), "排队中"),
}

data class DashPoint(val day: Long, val quota: Long)

data class ModelUse(
    val name: String,
    val quota: Long,
    val count: Long,
    val tokens: Long,
)

data class RecentUse(
    val model: String,
    val tokenName: String,
    val quota: Long,
    val prompt: Long,
    val completion: Long,
    val useTime: Long,
    val createdAt: Long,
)

data class Dashboard(
    val name: String,
    val username: String,
    val email: String,
    val role: Int,
    val group: String,
    val quota: Long,
    val used: Long,
    val requests: Long,
    val todayQuota: Long,
    val weekQuota: Long,
    val rpm: Long,
    val tpm: Long,
    val unit: Double,
    val tokenUsed: Long,
    val callCount: Long,
    val keyCount: Long,
    val taskTotal: Long,
    val taskRunning: Long,
    val taskQueued: Long,
    val affCount: Long,
    val affQuota: Long,
    val affHistory: Long,
    val bars: List<DashPoint>,
    val models: List<ModelUse>,
    val recent: List<RecentUse>,
)

data class TaskItem(
    val taskId: String,
    val platform: String,
    val action: String,
    val status: String,
    val progress: String,
    val model: String,
    val username: String,
    val quota: Long,
    val failReason: String,
    val videoUrl: String,
    val submitTime: Long,
    val startTime: Long,
    val finishTime: Long,
)

data class CodeItem(
    val id: Long,
    val name: String,
    val key: String,
    val quota: Long,
    val status: Int,
    val createdTime: Long,
)

data class KeyItem(
    val id: Long,
    val name: String,
    val key: String,
    val status: Int,
    val remain: Long,
    val used: Long,
    val unlimited: Boolean,
)

data class SiteUser(
    val id: Long,
    val username: String,
    val displayName: String,
    val email: String,
    val role: Int,
    val status: Int,
    val deleted: Boolean,
    val group: String,
    val quota: Long,
    val used: Long,
    val requests: Long,
    val affCount: Long,
    val affQuota: Long,
    val affHistory: Long,
    val remark: String,
    val createdAt: Long,
    val lastLoginAt: Long,
    val recent: List<RecentUse> = emptyList(),
)

class Portal(context: Context) {
    private val store = AccountStore(context.applicationContext)
    private val api = NewApiClient()

    var dashboard by mutableStateOf<Dashboard?>(null)
        private set
    var tasks by mutableStateOf<List<TaskItem>>(emptyList())
        private set
    var filter by mutableStateOf(TaskFilter.All)
        private set
    var selected by mutableStateOf<TaskItem?>(null)
        private set
    var codes by mutableStateOf<List<CodeItem>>(emptyList())
        private set
    var keys by mutableStateOf<List<KeyItem>>(emptyList())
        private set
    var users by mutableStateOf<List<SiteUser>>(emptyList())
        private set
    var userQuery by mutableStateOf("")
        private set
    var userTotal by mutableStateOf(0L)
        private set
    var selectedUser by mutableStateOf<SiteUser?>(null)
        private set
    var notice by mutableStateOf("")
    var unit by mutableStateOf(0.0)
        private set
    var homeTab by mutableStateOf(0)
    private val homeScroll = IntArray(4)
    private var loadedTaskFilter: TaskFilter? = null
    private var viewerRole: Int? = null
    private var userGeneration = 0

    fun keepScroll(page: Int, value: Int) {
        if (page in homeScroll.indices) homeScroll[page] = value
    }

    fun scrollAt(page: Int): Int = homeScroll.getOrElse(page) { 0 }

    suspend fun loadDashboard() {
        if (dashboard != null) return
        notice = ""
        val now = System.currentTimeMillis() / 1000
        val fortnight = now - 14L * 24 * 3600
        val week = now - 7L * 24 * 3600
        val loaded = coroutineScope {
            val self = async { api.getData(base(), token(), "/api/user/self").obj() }
            val today = async { api.getData(base(), token(), "/api/log/self/stat").obj() }
            val weekStat = async {
                api.getData(
                    base(),
                    token(),
                    "/api/log/self/stat?start_timestamp=$week&end_timestamp=$now",
                ).obj()
            }
            val series = async {
                api.getData(
                    base(),
                    token(),
                    "/api/data/self?start_timestamp=$fortnight&end_timestamp=$now",
                )
            }
            val recent = async {
                api.getData(base(), token(), "/api/log/self?p=1&page_size=8&type=2")
            }
            val keys = async { api.getData(base(), token(), "/api/token/?p=1&page_size=1") }
            val perUnit = async { readUnit() }
            val selfObj = self.await() ?: throw ApiException("没有读到用户数据")
            val staff = rememberStaff(selfObj.long("role").toInt())
            val tasks = async { countTasks(null, staff) }
            val running = async { countTasks("IN_PROGRESS", staff) }
            val queued = async {
                TaskFilter.Queued.statuses.sumOf { countTasks(it, staff) }
            }
            DashLoad(
                self = selfObj,
                today = today.await(),
                week = weekStat.await(),
                series = series.await().usage(),
                recent = recent.await().items().map { it.recent() },
                keys = keys.await().total(),
                tasks = tasks.await(),
                running = running.await(),
                queued = queued.await(),
                unit = perUnit.await(),
            )
        }
        unit = loaded.unit
        val self = loaded.self
        dashboard = Dashboard(
            name = self.text("display_name").ifBlank { self.text("username") },
            username = self.text("username"),
            email = self.text("email"),
            role = self.long("role").toInt(),
            group = self.text("group"),
            quota = self.long("quota"),
            used = self.long("used_quota"),
            requests = self.long("request_count"),
            todayQuota = loaded.today?.long("quota") ?: 0L,
            weekQuota = loaded.week?.long("quota") ?: 0L,
            rpm = loaded.today?.long("rpm") ?: 0L,
            tpm = loaded.today?.long("tpm") ?: 0L,
            unit = loaded.unit,
            tokenUsed = loaded.series.tokens,
            callCount = loaded.series.count,
            keyCount = loaded.keys,
            taskTotal = loaded.tasks,
            taskRunning = loaded.running,
            taskQueued = loaded.queued,
            affCount = self.long("aff_count"),
            affQuota = self.long("aff_quota"),
            affHistory = self.long("aff_history_quota"),
            bars = loaded.series.bars,
            models = loaded.series.models,
            recent = loaded.recent,
        )
    }

    fun showTasks(next: TaskFilter) {
        filter = next
    }

    suspend fun loadTasks(next: TaskFilter) {
        if (loadedTaskFilter == next && tasks.isNotEmpty()) {
            filter = next
            return
        }
        notice = ""
        filter = next
        val staff = staffView()
        val loaded = if (next.statuses.isEmpty()) {
            fetchTasks(null, staff)
        } else {
            coroutineScope {
                next.statuses.map { status ->
                    async { fetchTasks(status, staff) }
                }.flatMap { it.await() }
            }.distinctBy { it.taskId }
                .sortedByDescending { it.submitTime }
        }
        if (filter == next) {
            tasks = loaded
            loadedTaskFilter = next
        }
    }

    private fun rememberStaff(role: Int): Boolean {
        viewerRole = role
        return role >= 10
    }

    private suspend fun staffView(): Boolean {
        viewerRole?.let { return it >= 10 }
        dashboard?.role?.let { return rememberStaff(it) }
        val self = api.getData(base(), token(), "/api/user/self").obj()
            ?: throw ApiException("没有读到用户数据")
        return rememberStaff(self.long("role").toInt())
    }

    private fun taskQuery(status: String?, staff: Boolean, pageSize: Int): String = buildString {
        append(if (staff) "/api/task" else "/api/task/self")
        append("?p=1&page_size=").append(pageSize)
        if (!status.isNullOrBlank()) append("&status=").append(status)
    }

    private suspend fun fetchTasks(status: String?, staff: Boolean): List<TaskItem> {
        return api.getData(base(), token(), taskQuery(status, staff, 50)).items().map { it.task() }
    }

    private suspend fun countTasks(status: String?, staff: Boolean): Long {
        return api.getData(base(), token(), taskQuery(status, staff, 1)).total()
    }

    fun select(task: TaskItem) {
        selected = task
    }

    suspend fun previewUrl(taskId: String): String {
        val data = api.getData(base(), token(), "/api/task/$taskId/preview-url").obj()
        return data?.text("url").orEmpty()
    }

    suspend fun loadCodes() {
        notice = ""
        codes = api.getData(base(), token(), "/api/redemption/?p=1&page_size=50").items().map { it.code() }
    }

    suspend fun createCode(amount: Double): String {
        if (amount <= 0.0) throw ApiException("金额要大于 0")
        val perUnit = if (unit > 0.0) unit else readUnit().also { unit = it }
        val quota = amount * perUnit
        if (quota <= 0.0 || quota > Int.MAX_VALUE) throw ApiException("金额超出可创建范围")
        val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("MMdd-HHmm"))
        val body = buildJsonObject {
            put("name", stamp)
            put("count", 1)
            put("quota", quota.roundToInt())
            put("expired_time", 0)
        }.toString()
        val created = api.postData(base(), token(), "/api/redemption", body).array()
        val key = created.firstOrNull()?.textValue().orEmpty()
        if (key.isBlank()) throw ApiException("没有收到兑换码")
        try {
            loadCodes()
        } catch (error: kotlin.coroutines.cancellation.CancellationException) {
            throw error
        } catch (_: Exception) {
        }
        return key
    }

    fun selectUser(user: SiteUser) {
        selectedUser = user
    }

    fun openUserDirectory() {
        userQuery = ""
    }

    suspend fun loadUsers(keyword: String) {
        val trimmed = keyword.trim()
        val ticket = ++userGeneration
        notice = ""
        if (unit <= 0.0) unit = readUnit()
        val path = if (trimmed.isEmpty()) {
            "/api/user/?p=1&page_size=50"
        } else {
            "/api/user/search?keyword=${encode(trimmed)}&p=1&page_size=50"
        }
        val page = api.getData(base(), token(), path)
        if (ticket != userGeneration) return
        userQuery = trimmed
        users = page.items().map { it.siteUser() }
        userTotal = page.total()
    }

    suspend fun loadUser(id: Long) {
        notice = ""
        if (unit <= 0.0) unit = readUnit()
        val profile = api.getData(base(), token(), "/api/user/$id").obj()
            ?: throw ApiException("没有读到这个用户")
        val person = profile.siteUser()
        val recent = try {
            api.getData(
                base(),
                token(),
                "/api/log/?p=1&page_size=6&type=2&username=${encode(person.username)}",
            ).items().map { it.recent() }
        } catch (error: kotlin.coroutines.cancellation.CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyList()
        }
        val loaded = person.copy(recent = recent)
        selectedUser = loaded
        users = users.map { if (it.id == loaded.id) loaded else it }
    }

    suspend fun adjustBalance(id: Long, amount: Double, subtract: Boolean) {
        if (amount <= 0.0) throw ApiException("金额要大于 0")
        val perUnit = if (unit > 0.0) unit else readUnit().also { unit = it }
        val quota = amount * perUnit
        if (quota <= 0.0 || quota > Int.MAX_VALUE) throw ApiException("金额超出可调整范围")
        if (id > Int.MAX_VALUE) throw ApiException("用户编号无效")
        val body = buildJsonObject {
            put("id", id.toInt())
            put("action", "add_quota")
            put("mode", if (subtract) "subtract" else "add")
            put("value", quota.roundToInt())
        }.toString()
        api.postData(base(), token(), "/api/user/manage", body)
        loadUser(id)
    }

    suspend fun loadKeys() {
        notice = ""
        keys = api.getData(base(), token(), "/api/token/?p=1&page_size=50").items().map { it.keyItem() }
    }

    private suspend fun readUnit(): Double {
        val data = api.getData(base(), token(), "/api/status").obj()
        return data?.double("quota_per_unit") ?: 0.0
    }

    private fun base(): String = store.baseUrl

    private fun token(): String {
        val value = store.accessToken
        if (value.isBlank()) throw ApiException("登录已失效")
        return value
    }
}

internal fun money(quota: Long, unit: Double): String {
    if (unit <= 0.0) return quota.toString()
    val value = quota.toDouble() / unit
    return if (value >= 100.0) "%.0f".format(value) else "%.2f".format(value)
}

internal fun userStatusName(status: Int, deleted: Boolean): String = when {
    deleted -> "已删除"
    status == 1 -> "启用"
    status == 2 -> "禁用"
    else -> "未知"
}

internal fun roleName(role: Int): String = when (role) {
    100 -> "系统超管"
    10 -> "管理员"
    else -> "普通用户"
}

internal fun taskStatusName(status: String): String = when (status) {
    "NOT_START" -> "未开始"
    "SUBMITTED" -> "已提交"
    "QUEUED" -> "排队中"
    "IN_PROGRESS" -> "进行中"
    "RETRY_PENDING" -> "等待重试"
    "SUCCESS" -> "成功"
    "FAILURE" -> "失败"
    else -> status.ifBlank { "未知" }
}

internal fun codeStatusName(status: Int): String = when (status) {
    1 -> "可用"
    2 -> "禁用"
    3 -> "已使用"
    else -> "未知"
}

internal fun keyStatusName(status: Int): String = when (status) {
    1 -> "启用"
    2 -> "禁用"
    3 -> "过期"
    4 -> "用尽"
    else -> "未知"
}

internal fun clock(seconds: Long): String {
    if (seconds <= 0L) return "—"
    return java.time.Instant.ofEpochSecond(seconds)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))
}

private fun JsonElement?.obj(): JsonObject? = this as? JsonObject

private fun JsonElement?.items(): List<JsonObject> {
    val array = (this as? JsonObject)?.get("items") as? JsonArray ?: return emptyList()
    return array.mapNotNull { it as? JsonObject }
}

private fun JsonElement?.array(): List<JsonElement> = (this as? JsonArray)?.toList().orEmpty()

private data class DashLoad(
    val self: JsonObject,
    val today: JsonObject?,
    val week: JsonObject?,
    val series: UsageSeries,
    val recent: List<RecentUse>,
    val keys: Long,
    val tasks: Long,
    val running: Long,
    val queued: Long,
    val unit: Double,
)

private data class UsageSeries(
    val bars: List<DashPoint>,
    val models: List<ModelUse>,
    val tokens: Long,
    val count: Long,
)

private fun JsonElement?.total(): Long = (this as? JsonObject)?.long("total") ?: 0L

private fun JsonElement?.usage(): UsageSeries {
    val rows = this as? JsonArray ?: return UsageSeries(emptyList(), emptyList(), 0L, 0L)
    val days = linkedMapOf<Long, Long>()
    val models = linkedMapOf<String, Triple<Long, Long, Long>>()
    var tokens = 0L
    var count = 0L
    for (row in rows) {
        val item = row as? JsonObject ?: continue
        val quota = item.long("quota")
        val calls = item.long("count")
        val used = item.long("token_used")
        val day = item.long("created_at") / 86_400L
        days[day] = (days[day] ?: 0L) + quota
        val name = item.text("model_name").ifBlank { "未命名" }
        val current = models[name]
        models[name] = Triple(
            (current?.first ?: 0L) + quota,
            (current?.second ?: 0L) + calls,
            (current?.third ?: 0L) + used,
        )
        tokens += used
        count += calls
    }
    return UsageSeries(
        bars = days.entries.sortedBy { it.key }.map { DashPoint(it.key, it.value) },
        models = models.entries
            .sortedByDescending { it.value.first }
            .take(6)
            .map { ModelUse(it.key, it.value.first, it.value.second, it.value.third) },
        tokens = tokens,
        count = count,
    )
}

private fun JsonObject.recent(): RecentUse = RecentUse(
    model = text("model_name"),
    tokenName = text("token_name"),
    quota = long("quota"),
    prompt = long("prompt_tokens"),
    completion = long("completion_tokens"),
    useTime = long("use_time"),
    createdAt = long("created_at"),
)

private fun JsonObject.text(name: String): String = this[name].textValue()

private fun JsonElement?.textValue(): String {
    val primitive = this as? JsonPrimitive ?: return ""
    return primitive.contentOrNull.orEmpty()
}

private fun JsonObject.long(name: String): Long {
    val primitive = this[name] as? JsonPrimitive ?: return 0L
    return primitive.longOrNull ?: primitive.intOrNull?.toLong() ?: primitive.contentOrNull?.toLongOrNull() ?: 0L
}

private fun JsonObject.double(name: String): Double {
    val primitive = this[name] as? JsonPrimitive ?: return 0.0
    return primitive.contentOrNull?.toDoubleOrNull() ?: 0.0
}

private fun JsonObject.bool(name: String): Boolean = (this[name] as? JsonPrimitive)?.booleanOrNull == true

private fun JsonObject.task(): TaskItem = TaskItem(
    taskId = text("task_id"),
    platform = text("platform"),
    action = text("action"),
    status = text("status"),
    progress = text("progress"),
    model = text("origin_model"),
    username = text("username"),
    quota = long("quota"),
    failReason = text("fail_reason"),
    videoUrl = text("video_url").ifBlank { text("result_url") },
    submitTime = long("submit_time"),
    startTime = long("start_time"),
    finishTime = long("finish_time"),
)

private fun JsonObject.code(): CodeItem = CodeItem(
    id = long("id"),
    name = text("name"),
    key = text("key"),
    quota = long("quota"),
    status = long("status").toInt(),
    createdTime = long("created_time"),
)

private fun encode(value: String): String =
    java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

private fun JsonObject.removed(): Boolean {
    val stamp = this["DeletedAt"] ?: this["deleted_at"] ?: return false
    val text = stamp.textValue()
    return text.isNotBlank() && text != "null"
}

private fun JsonObject.siteUser(): SiteUser = SiteUser(
    id = long("id"),
    username = text("username"),
    displayName = text("display_name"),
    email = text("email"),
    role = long("role").toInt(),
    status = long("status").toInt(),
    deleted = removed(),
    group = text("group"),
    quota = long("quota"),
    used = long("used_quota"),
    requests = long("request_count"),
    affCount = long("aff_count"),
    affQuota = long("aff_quota"),
    affHistory = long("aff_history_quota"),
    remark = text("remark"),
    createdAt = long("created_at"),
    lastLoginAt = long("last_login_at"),
)

private fun JsonObject.keyItem(): KeyItem = KeyItem(
    id = long("id"),
    name = text("name"),
    key = text("key"),
    status = long("status").toInt(),
    remain = long("remain_quota"),
    used = long("used_quota"),
    unlimited = bool("unlimited_quota"),
)
