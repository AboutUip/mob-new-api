# new-api 对外接口

本文只覆盖登录、会话续期、任务日志、用户与余额、兑换码、用户等级。依据当前仓库 `heihuafu-new-api` 的实现。路径都挂在站点根下，例如 `https://example.com/api/user/login`。

成功时 HTTP 状态多为 200，正文是：

```json
{ "success": true, "message": "", "data": {} }
```

`success` 为 false 时以 `message` 为准。登录会话相关的失败会额外带 `code`，并用 401、409 或 429。

已登录的请求带：

```http
Authorization: Bearer <access_token>
```

`access_token` 来自登录或刷新，约 15 分钟有效。刷新令牌不在 JSON 里，在 Cookie `new_api_refresh` 中，路径是 `/api/user/auth`，`HttpOnly`。

列表用查询参数 `p`（页码，从 1 开始）和 `page_size`（默认 10，最大 100）。返回：

```json
{ "page": 1, "page_size": 10, "total": 0, "items": [] }
```

额度字段 `quota` 是站内整数。换成页面上的金额时，除以 `GET /api/status` 里的 `quota_per_unit`。

## 登录

先看 `GET /api/status`，不用登录。和登录有关的字段：

| 字段 | 含义 |
|---|---|
| `password_login_enabled` | 为 false 时密码登录被关闭 |
| `turnstile_check` | 为 true 时登录必须带人机验证 |
| `turnstile_site_key` | 验证组件用的站点密钥 |

密码登录：

```http
POST /api/user/login
Content-Type: application/json

{"username": "用户名", "password": "密码"}
```

`username` 按用户名匹配。站点打开 Turnstile 时，地址要带 `?turnstile=<验证结果>`，否则直接失败，提示 token 为空。

账号开了两步验证时，这次还不会发会话，而是：

```json
{
  "success": true,
  "data": {
    "require_2fa": true,
    "flow_token": "一次性流程令牌",
    "expires_at": 1730000000
  }
}
```

`flow_token` 大约 5 分钟内有效，只能用一次。接着：

```http
POST /api/user/login/2fa

{"flow_token": "上一步的令牌", "code": "6位动态码或备用码"}
```

验证通过后的响应和普通登录成功相同。

登录成功：

```json
{
  "success": true,
  "data": {
    "access_token": "短期令牌",
    "token_type": "Bearer",
    "access_expires_at": 1730000900,
    "user": { "id": 1, "username": "name", "role": 1, "quota": 500000 },
    "session": {
      "sid": "会话编号",
      "current": true,
      "login_method": "password",
      "expires_at": 1732592000
    }
  }
}
```

同时 `Set-Cookie` 写入 `new_api_refresh`。之后的管理请求用 `access_token`。`user.role` 就是等级，见最后一节。`user` 里还有余额，见用户一节。响应里没有密码。

本仓库的登录正文是明文密码，靠 HTTPS 保护。上游新版本可以用环境变量打开登录体加密：`GET /api/status` 会出现 `password_login_encryption_enabled`。为 true 时先 `GET /api/user/login/encryption-key` 取公钥和 `kid`，再提交 `password_encrypted` 与 `encryption_key_id`，不再提交 `password`。本仓库没有这条加密路径。

Passkey 和第三方登录是另一套流程，这里不写。

## 登录状态刷新

访问令牌快到期时：

```http
POST /api/user/auth/refresh
Cookie: new_api_refresh=<登录时下发的值>
```

没有请求体。客户端内存里已经有会话编号时，加上 `X-Auth-Session: <sid>`。Cookie 里的会话和这个编号不一致时返回 `409`，`code` 为 `AUTH_SESSION_MISMATCH`，不会换掉现有会话。冷启动还没有编号时可以不带头。

成功时正文和新登录一样，包含新的 `access_token`、`user`、`session`，并换一张新的刷新 Cookie。旧的刷新值随即作废。

失败时：

| HTTP | code | 何时 |
|---|---|---|
| 401 | `AUTH_UNAUTHORIZED` | Cookie 缺失或无法识别 |
| 401 | `AUTH_SESSION_REVOKED` | 会话已退出或被作废 |
| 409 | `AUTH_SESSION_MISMATCH` | `X-Auth-Session` 和 Cookie 不是同一次登录 |
| 409 | `AUTH_REFRESH_RACE` | 并发刷新冲突 |
| 500 | `AUTH_INTERNAL_ERROR` | 服务端会话存储失败 |

站点把刷新 Cookie 配成仅 HTTPS 时，刷新请求还要带该站自己的 `Origin`。Cookie 路径只覆盖 `/api/user/auth`，别的接口不会带上它。

退出是 `POST /api/user/auth/logout`，同样带刷新 Cookie。内存里有 `sid` 时也带 `X-Auth-Session`。

## 仪表盘

仪表盘只读。页面上的金额用额度除以 `GET /api/status` 的 `quota_per_unit`。`quota_per_unit` 小于等于 0 时直接显示额度整数。

当前用户见上一节的 `GET /api/user/self`。

今日消耗：

```http
GET /api/log/self/stat
Authorization: Bearer <access_token>
```

可以加 `type`、`start_timestamp`、`end_timestamp`、`token_name`、`model_name`、`channel`、`group`。开始和结束都不传，或传 0 时，服务端按北京时间的今天计算。

`data`：

| 字段 | 含义 |
|---|---|
| `quota` | 这段时间用掉的额度 |
| `rpm` | 每分钟请求 |
| `tpm` | 每分钟 token |

按天的用量，用来画图。时间是 Unix 秒，跨度不能超过 2592000 秒，否则 `success` 为 false，`message` 是「时间跨度不能超过 1 个月」。

```http
GET /api/data/self?start_timestamp=1730000000&end_timestamp=1731200000
Authorization: Bearer <access_token>
```

`data` 是数组，每条主要有 `created_at`、`model_name`、`count`、`quota`、`token_used`。响应根上还有 `summary`：`gross_quota`、`refund_quota`、`net_quota`。它和 `data` 同级，不在 `data` 里面。

最近消耗记录：

```http
GET /api/log/self?p=1&page_size=8&type=2
Authorization: Bearer <access_token>
```

`type`：`1` 充值，`2` 消耗，`3` 管理，`4` 系统，`5` 错误，`6` 退款，`7` 登录。不传则不限类型。还可以加 `start_timestamp`、`end_timestamp`、`token_name`、`model_name`、`group`、`request_id`。

`items` 里和仪表盘有关的字段：

| 字段 | 含义 |
|---|---|
| `created_at` | Unix 秒 |
| `model_name` | 模型 |
| `token_name` | 密钥名 |
| `quota` | 这条记录的额度 |
| `prompt_tokens` | 输入 token |
| `completion_tokens` | 输出 token |
| `use_time` | 耗时，秒 |
| `is_stream` | 是否流式 |

任务数量用任务列表的 `total`，`page_size=1` 即可。密钥数量同样看 `GET /api/token/` 的 `total`。`GET /api/user/self` 里还有 `aff_count`、`aff_quota`、`aff_history_quota`，分别是邀请人数、待用邀请额度和累计邀请额度。

## 任务日志

任务日志是异步生成任务，不是调用消耗日志。

当前用户自己的记录：

```http
GET /api/task/self?p=1&page_size=20
Authorization: Bearer <access_token>
```

管理员看全站：

```http
GET /api/task?p=1&page_size=20
Authorization: Bearer <access_token>
```

普通用户调用全站接口会被拒绝。

不带 `status` 时是全部任务的预览。接口一次只接受一个精确状态。进行中是 `IN_PROGRESS`。排队中要包含还没跑起来的几种：`QUEUED`、`SUBMITTED`、`NOT_START`、`RETRY_PENDING`。

两边都可以加这些查询参数。时间是 Unix 秒，不传表示不限制。

| 参数 | 含义 |
|---|---|
| `platform` | 任务平台 |
| `task_id` | 任务号 |
| `status` | 状态，见下表 |
| `action` | 动作 |
| `start_timestamp` | 起始时间 |
| `end_timestamp` | 结束时间 |
| `channel_id` | 渠道。只在全站接口生效 |

`items` 里每条的主要字段：

| 字段 | 含义 |
|---|---|
| `task_id` | 任务号 |
| `platform` | 平台 |
| `action` | 动作 |
| `status` | 状态 |
| `progress` | 进度，例如 `30%` |
| `fail_reason` | 失败原因 |
| `quota` | 这条任务占用的额度 |
| `origin_model` | 用户提交时的模型名 |
| `video_url` | 成功后的视频直链；旧字段 `result_url` 仍可能出现 |
| `submit_time` / `start_time` / `finish_time` | Unix 秒 |
| `data` | 任务结果原文 |
| `username` | 仅全站列表返回 |
| `channel_name` | 仅全站列表返回 |

状态值：

| 值 | 含义 |
|---|---|
| `NOT_START` | 未开始 |
| `SUBMITTED` | 已提交 |
| `QUEUED` | 排队 |
| `IN_PROGRESS` | 进行中 |
| `RETRY_PENDING` | 等待重试 |
| `SUCCESS` | 成功 |
| `FAILURE` | 失败 |
| `UNKNOWN` | 未知 |

成功任务要单独取可播放地址：

```http
GET /api/task/<task_id>/preview-url
Authorization: Bearer <access_token>
```

本人可以看自己的任务；管理员可以看别人的。任务不是 `SUCCESS` 时返回 400。成功时 `data.url` 是上游视频地址。

## 用户与余额

当前登录用户：

```http
GET /api/user/self
Authorization: Bearer <access_token>
```

和余额、身份有关的字段：

| 字段 | 含义 |
|---|---|
| `id` | 数字用户编号 |
| `username` | 用户名 |
| `display_name` | 显示名 |
| `role` | 等级，见最后一节 |
| `status` | `1` 启用，`2` 禁用 |
| `group` | 分组 |
| `quota` | 剩余额度 |
| `used_quota` | 已用额度 |
| `request_count` | 请求次数 |
| `email` | 邮箱 |

登录和刷新返回的 `user` 是同一套字段。

管理员看用户列表：

```http
GET /api/user/?p=1&page_size=20&sort_by=quota&sort_order=desc
Authorization: Bearer <access_token>
```

`sort_by` 可以是 `id`、`username`、`quota`、`group`、`created_at`、`last_login_at`。`sort_order` 为 `asc` 或 `desc`。不传时按 `id` 降序。列表包含已软删除的用户，响应里不含密码。

搜索：

```http
GET /api/user/search?keyword=abc&group=default&role=1&status=1&p=1
```

`keyword` 匹配用户名、显示名、邮箱；纯数字时也匹配 `id`。`status=-1` 只看已删除用户。

单个用户：

```http
GET /api/user/<id>
```

只能看等级比自己低的用户。系统超管可以看同级以外的保护规则见下。响应不含密码。

改余额：

```http
POST /api/user/manage
Authorization: Bearer <access_token>

{"id": 12, "action": "add_quota", "mode": "add", "value": 500000}
```

`mode`：

| mode | 效果 |
|---|---|
| `add` | 在现有额度上增加 `value`，`value` 必须大于 0 |
| `subtract` | 扣减 `value`，`value` 必须大于 0 |
| `override` | 把剩余额度直接写成 `value` |

成功只返回 `success: true`，不带回新余额。需要再读 `GET /api/user/<id>`。

同一接口还能改账号状态，仍然要求操作者等级高于目标，且不能动系统超管：

| action | 效果 |
|---|---|
| `disable` | 禁用 |
| `enable` | 启用 |
| `delete` | 删除 |
| `promote` | 升为管理员。只有系统超管可以做 |
| `demote` | 降回普通用户 |

管理员不能操作另一名管理员。系统超管不能被禁用、删除或降级。

## 兑换码

以下接口都要管理员。创建和用户兑换另外要求站长已经确认支付合规，否则直接失败。

创建：

```http
POST /api/redemption
Authorization: Bearer <access_token>

{"name": "活动", "count": 10, "quota": 500000, "expired_time": 0}
```

`name` 为 1 到 20 个字符。`count` 为 1 到 100，一次生成这么多个码。`quota` 是每个码的额度。客户端把用户输入的金额乘以 `quota_per_unit` 得到 `quota`，一次只建 1 个，名称自动生成，`expired_time` 为 0。`expired_time` 为 0 表示不过期，否则必须是尚未过去的 Unix 秒。

成功时 `data` 是兑换码字符串数组。码只在这次响应里完整出现。

列表和搜索：

```http
GET /api/redemption/?p=1&page_size=20
GET /api/redemption/search?keyword=活动&status=1&p=1
GET /api/redemption/<id>
```

单条字段：

| 字段 | 含义 |
|---|---|
| `id` | 编号 |
| `name` | 名称 |
| `key` | 兑换码 |
| `quota` | 面额 |
| `status` | `1` 可用，`2` 禁用，`3` 已使用 |
| `user_id` | 创建者 |
| `used_user_id` | 使用者，未使用时为 0 |
| `created_time` | 创建时间，Unix 秒 |
| `redeemed_time` | 使用时间 |
| `expired_time` | 过期时间，0 为不过期 |

修改整条：

```http
PUT /api/redemption

{"id": 3, "name": "新名称", "quota": 100000, "expired_time": 0}
```

只改状态时加上查询参数 `status_only=true`，正文带 `id` 和 `status`。

删除一条：`DELETE /api/redemption/<id>`。清掉已失效的码：`DELETE /api/redemption/invalid`，`data` 是删除条数。

用户使用兑换码：

```http
POST /api/user/topup
Authorization: Bearer <access_token>

{"key": "兑换码"}
```

成功时 `data` 是这次加到账上的额度。失败时统一返回兑换失败，不区分码不存在、已使用或已过期。同一用户不能并发兑换。

## 用户等级

等级是整数，放在登录、刷新和 `GET /api/user/self` 的 `role` 上。

| role | 是谁 |
|---|---|
| `1` | 普通用户 |
| `10` | 管理员 |
| `100` | 系统超管 |

判断当前用户时只看这个数。`1` 是普通用户，`100` 是系统超管。`10` 能进管理功能，但不能改系统设置，也不能管理另一名管理员或超管。

`permissions` 是界面能力，不能代替 `role`。其中 `sidebar_settings` 对超管为 false，只表示超管没有“自定义边栏”这一项。
