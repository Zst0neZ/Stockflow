# StockFlow 当前 API 文档

更新日期为 2026-12-02。本文依据仓库中的 Controller、Service、安全配置和异常处理器说明当前接口。产品规划和数据库结构另见 [PRD.md](PRD.md) 与 [DATABASE.md](DATABASE.md)。

> 商品、仓库、当前库存和流水列表统一返回分页对象：`content`、`page`、`size`、`totalElements`、`totalPages`。页码从 0 开始，默认每页 20 条，每页允许 1～100 条。

## 1. 基本约定

- 开发后端默认地址：`http://localhost:8080`，本机也可使用 `http://127.0.0.1:8080`。
- 业务接口前缀：`/api`。Actuator 使用独立前缀 `/actuator`。
- 有 JSON 请求正文时使用 `Content-Type: application/json`。
- 成功响应直接返回对应 JSON，没有统一的 `data`、`code` 包装。
- 接口 ID 类型以字段表为准：注册的 `userId` 是数字，登录 `user.id` 和 `/me` 的 `userId` 是字符串；当前尚未统一。
- 示例账号仅用于说明，不代表数据库已经存在该用户。向真实服务发送注册请求会写入开发数据库。

## 2. 认证规则

登录成功后，受保护请求携带：

```http
Authorization: Bearer <登录返回的完整 token>
```

当前安全配置：

| 请求 | 规则 |
|---|---|
| `POST /api/auth/register` | 允许匿名调用 |
| `POST /api/auth/login` | 允许匿名调用 |
| 已暴露的 `GET /actuator/**` | 允许匿名调用；目前只暴露 `health` 端点及默认发现入口 |
| Spring 内部 `ERROR` 分发 | 允许处理，避免错误响应再次被权限规则拦截 |
| `/api/users`、`/api/users/**`、`/api/knowledge`、`/api/knowledge/**` | 要求 `admin` |
| 商品、仓库新增、编辑与启停，单条库存操作和批量执行 | 要求 `operator` |
| 商品、仓库、库存和流水查询，批量预览，AI 聊天和会话删除 | 要求有效登录 |
| 其他普通请求 | 要求有效登录 |

公开接口通常不携带 `Authorization`。如果主动携带无效 Bearer Token，JWT 过滤器仍可能在进入公开接口前拒绝该请求；前端的 `requiresAuth: false` 会省略 Token。

JWT 使用 HS256，签发有效期为 15 分钟。包含 `iss=stockflow`、`sub=用户 ID 字符串`、`iat`、`exp`、`roles`、`authVersion`。解码器验证签名、时间和 `iss=stockflow`，并检查用户存在、账号启用、Token 包含过期时间和数值安全版本，且 `authVersion` 与数据库相等。默认时间检查允许一定时钟偏差，因此不能把本地精确满 15 分钟视为所有环境的拒绝边界。当前没有受众 `aud` 校验逻辑。

身份认证使用 `STATELESS`，不依靠服务器 Session 保存登录状态。当前 API 使用请求头 Bearer Token，CSRF 已关闭。

当前边界：

- `roles` 映射为 Spring Security 权限 `ROLE_admin`、`ROLE_operator`、`ROLE_viewer`。多角色权限取并集。库存执行需要显式分配 `operator`。
- `enabled` 在登录及每次 JWT 认证时检查；数据库中被停用或删除的用户后续请求被拒绝。
- `authVersion` 与数据库比较。通过角色修改接口实际变更角色后，版本增加，被修改用户的全部旧 Token 在后续请求中返回 401。已在处理中的请求不保证立即中断。
- 无刷新 Token、修改密码、服务端退出或 Token 撤销接口。
- 前端退出仅清空 Pinia；已经签发的 Token 在服务端不会因此立即失效。

## 3. 接口总览

| 方法 | 路径 | 用途 | 成功状态 | 需要认证 |
|---|---|---|---|---|
| POST | `/api/auth/register` | 创建用户并分配 `viewer` | 201 | 否 |
| POST | `/api/auth/login` | 验证账号密码，返回 Token 和资料 | 200 | 否 |
| GET | `/api/auth/me` | 读取已认证 Token 中的用户 ID | 200 | 是 |
| GET | `/api/users` | 查询用户列表和角色 | 200 | 是，必须有 `admin` |
| PUT | `/api/users/{userId}/roles` | 替换其他用户的角色集合 | 200 | 是，必须有 `admin` |
| GET | `/api/products`、`/api/warehouses` | 商品、仓库分页 | 200 | 是 |
| POST | `/api/products`、`/api/warehouses` | 新增商品、仓库 | 201 | 是，必须有 `operator` |
| PUT | `/api/products/{id}`、`/api/warehouses/{id}` | 编辑商品、仓库 | 200 | 是，必须有 `operator` |
| PATCH | `/api/products/{id}/status`、`/api/warehouses/{id}/status` | 启用或停用商品、仓库 | 200 | 是，必须有 `operator` |
| GET | `/api/inventory`、`/api/inventory/transactions` | 当前库存、低库存与流水分页 | 200 | 是 |
| POST | `/api/inventory/transactions` | 执行单条库存操作 | 201 | 是，必须有 `operator` |
| POST | `/api/inventory/operations/preview` | 预览库存批次 | 200 | 是 |
| POST | `/api/inventory/operations/batch` | 执行库存批次 | 201 | 是，必须有 `operator` |
| POST | `/api/ai/chat` | 连续问答、库存查询、草稿与知识检索 | 200 | 是 |
| DELETE | `/api/ai/conversations/{conversationId}` | 删除当前用户的对话上下文 | 204 | 是 |
| POST | `/api/knowledge/reindex`、`/api/knowledge/search` | 知识索引导入、召回诊断 | 200 | 是，必须有 `admin` |
| GET | `/actuator/health` | Actuator 健康检查 | 通常 200 | 否 |
| GET | `/actuator` | Actuator 默认端点发现入口 | 通常 200 | 否 |

## 4. 用户注册

```http
POST /api/auth/register
Content-Type: application/json
```

### 请求字段

| 字段 | JSON 类型 | 必填 | 当前校验 |
|---|---|---|---|
| `username` | string | 是 | 非空白；4～16 个 ASCII 字母、数字、下划线或短横线；账号唯一 |
| `password` | string | 是 | 非空白；Java 字符串长度 8～20；Service 还检查 UTF-8 字节数不超过 72 |
| `displayName` | string | 是 | 非空白；Java 字符串长度不超过 50 |

```json
{
  "username": "demo_viewer",
  "password": "Example123",
  "displayName": "演示查看者"
}
```

### 成功响应

HTTP `201 Created`：

```json
{
  "userId": 1,
  "message": "注册成功"
}
```

`userId` 为数字，具体值由数据库生成。注册不会直接登录，也不返回 Token。

注册在事务中创建 `users` 和对应的 `user_roles` 关联；密码以 BCrypt 哈希保存，默认角色编码为 `viewer`。当前允许匿名注册，与 PRD 最终要求的“管理员创建账号”存在差异，部署前须明确是否保留该能力。

### 常见失败

| 状态 | `message` 示例 | 原因 |
|---|---|---|
| 400 | `账号不能为空`、`账号格式不正确`、`密码长度必须在8到20之间` | 参数校验失败，只返回其中一条有效提示，选择顺序不作为接口约定 |
| 400 | `密码长度不能超过72字节` | Service 密码字节长度检查失败 |
| 409 | `账号已存在` | 用户名已存在，Service 主动拒绝 |
| 500 | `服务器内部异常，请稍后重试` | 例如默认 `viewer` 角色缺失，或未单独处理的数据库异常 |

并发注册同名账号时，数据库唯一约束最终阻止重复，但当前没有专门将这种竞争造成的数据库异常转换为 `409`；可能返回统一的 `500`。这不属于已经实现的并发业务错误处理。

## 5. 用户登录

```http
POST /api/auth/login
Content-Type: application/json
```

| 字段 | JSON 类型 | 必填 | 当前校验 |
|---|---|---|---|
| `username` | string | 是 | 非空白；按账号查询数据库 |
| `password` | string | 是 | 非空白；通过 BCrypt 与保存的密码哈希匹配 |

```json
{
  "username": "demo_viewer",
  "password": "Example123"
}
```

### 成功响应

HTTP `200 OK`：

```json
{
  "token": "<JWT 字符串>",
  "tokenType": "Bearer",
  "user": {
    "id": "1",
    "username": "demo_viewer",
    "displayName": "演示查看者",
    "roles": ["viewer"]
  }
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `token` | string | 后续请求携带的完整 JWT；不是 `accessToken` 字段 |
| `tokenType` | string | 当前固定为 `Bearer` |
| `user` | object | 本次登录时读取的用户资料；不是 `userInfo` 字段 |
| `user.id` | string | 用户 ID |
| `user.username` | string | 账号 |
| `user.displayName` | string | 显示名称 |
| `user.roles` | string[] | 角色编码，当前使用小写；列表顺序不固定 |

接口不返回密码或密码哈希。当前响应没有 `expiresIn` 或刷新 Token 字段。成功登录不更新用户的最后登录时间，因为当前没有相应字段和逻辑。

### 常见失败

| 状态 | `message` | 原因 |
|---|---|---|
| 400 | `Username cannot be blank` / `Password cannot be blank` | 当前登录请求的必填校验提示仍为英文 |
| 401 | `账号或密码错误` | 用户不存在，或启用用户的密码不匹配 |
| 403 | `账号已被禁用` | 找到账号后发现 `enabled=false`；当前先检查启用状态，再比较密码 |
| 500 | `服务器内部异常，请稍后重试` | 未预期异常，例如 Token 签发失败 |

## 6. 查询当前身份

```http
GET /api/auth/me
Authorization: Bearer <token>
```

无请求正文。成功返回 HTTP `200 OK`：

```json
{
  "userId": "1"
}
```

Controller 只读取已认证 JWT 的 `sub`，不返回完整 `user` 对象。进入 Controller 之前，JWT 验证器已经检查数据库中的用户状态和安全版本；它不会返回最新显示名称或完整角色资料。

未携带有效 Token 时返回 HTTP `401`，正文见统一错误规则。

## 7. 管理员查询用户列表

```http
GET /api/users
Authorization: Bearer <包含 admin 角色的 token>
```

无请求正文，当前无查询参数。成功返回 HTTP `200` 和 JSON 数组，按用户 ID 升序：

```json
[
  {
    "id": "1",
    "username": "demo_viewer",
    "displayName": "演示查看者",
    "enabled": true,
    "roles": ["viewer"]
  }
]
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | string | 用户 ID |
| `username` | string | 账号 |
| `displayName` | string | 显示名称 |
| `enabled` | boolean | 账号是否启用；列表同时包含启用和停用用户 |
| `roles` | string[] | 当前数据库中的角色编码，按字母序返回 |

该接口读取数据库中的最新用户和关联角色，不返回密码、密码哈希或 `authVersion`。无数据时返回 `[]`，不修改数据库。当前为开发阶段的非分页列表，暂未实现搜索、筛选或数量限制；用户量增长前应补分页。

无有效 Token 返回 `401`；只有 `viewer` 或 `operator` 返回 `403`，提示 `没有权限执行此操作`；`admin` 或 `admin + operator` 可访问。请求者角色取自通过状态和版本验证的 JWT，被列表查询的用户资料则从数据库读取。

当前第一个 Admin 由开发者在数据库中维护指定用户的 `user_roles` 关联，再重新登录取得新 Token；不需要改表或迁移。用户创建和账号启停管理接口尚未实现。

### 替换其他用户的角色

```http
PUT /api/users/7/roles
Authorization: Bearer <管理员 token>
Content-Type: application/json
```

```json
{
  "roles": ["viewer", "operator"]
}
```

- `userId` 为被修改用户 ID，当前操作者从已认证 JWT 取得，不接受客户端传入操作者 ID。
- `roles` 是完整替换集合，不是追加操作。必须提供 1～3 个不重复的编码，只允许 `admin`、`operator`、`viewer`；不能为 null 或空数组。
- 支持 Viewer → Operator、Operator → Viewer、授予 Admin 及多角色组合。
- 当前 Admin 不能修改自己的角色，必须由其他管理员修改，返回 403：`请由其他管理员修改你的角色`。
- 更新时再次查询操作者当前数据库角色及启用状态，不能只依赖请求刚进入时的 JWT 快照。
- 移除 Admin 时保护最后一个启用管理员，违反时返回 409：`不能移除最后一个启用管理员的角色`。
- 在同一事务中替换 `user_roles` 并将 `users.auth_version` 增加 1。角色无变化时不增加版本。
- 所有通过本服务的角色修改先锁定预置 Admin 角色记录，再锁定操作者和目标用户，串行处理管理员数量检查。这不约束绕过应用执行的手动 SQL。

成功返回 200 和更新后的 `UserResponse`：

```json
{
  "id": "7",
  "username": "viewer_test",
  "displayName": "测试用户",
  "enabled": true,
  "roles": ["operator", "viewer"]
}
```

失败：400 为角色参数非法或缺少角色配置，401 为认证失效，403 为无管理权限或修改自己，404 为目标用户不存在，409 为最后管理员保护。正文仍统一为 `message`。成功不会替被修改用户签发新 Token；该用户需要自行重新登录。

## 8. 健康检查和发现入口

```http
GET /actuator/health
```

应用健康时通常返回 HTTP `200`：

```json
{
  "status": "UP"
}
```

这是 Spring Boot Actuator 提供的端点，会受数据库等健康指标影响。应用可响应但报告 `DOWN` 等不健康状态时，默认通常返回 `503` 和 Actuator 自己的健康 JSON。若应用根本未启动或端口不通，客户端得到连接错误，而不是 HTTP 错误响应。

`GET /actuator` 是框架默认的发现入口，返回 `_links`，其中链接使用当前服务地址，可能包含模板变量。这里只配置暴露 `health`，并不因为安全规则允许 `/actuator/**` 就自动暴露所有管理端点。

健康状态响应不是业务异常，不能保证符合下面的 `{ "message": ... }` 错误正文。

## 9. 统一错误响应

业务接口的 Controller/Service 异常和当前 Security 认证/授权拒绝响应使用：

```json
{
  "message": "具体错误提示"
}
```

- HTTP 状态码放在 HTTP 响应状态中，不重复放进正文。
- 盘点预览缺失或过期时，错误正文另含机器可读的 `code: "INVENTORY_PREVIEW_STALE"`。其他业务错误沿用 `message`。
- 前端显示 `message`，不依靠提示文字判断权限。
- 参数校验只返回一条有效字段提示，不返回完整字段错误列表。
- 原始 SQL、堆栈和内部异常原因不直接返回客户端；未预期异常写入后端日志。
- 此约定针对应用已配置的处理路径；代理错误、网络故障、Actuator 健康响应等不一定遵循该格式，前端需保留兜底提示。

### 状态码

| 状态 | 当前用途 |
|---|---|
| 200 | 登录、查询、编辑、预览或 AI 问答成功 |
| 201 | 注册、新建基础资料或执行库存操作成功 |
| 204 | AI 会话删除已处理 |
| 400 | 字段校验失败、请求正文不合法等 |
| 401 | 登录凭据错误，或缺失/无效/过期 Token |
| 403 | 停用账号登录，或安全授权拒绝 |
| 404 | 认证通过后请求不存在的资源等 MVC 错误；受保护路径可能先返回 401 |
| 405 | 请求方式不支持；同样可能先受到 Security 检查 |
| 409 | 唯一编号冲突、库存业务规则拒绝、盘点预览过期或 AI 会话繁忙等 |
| 429 | AI 聊天超过用户额度 |
| 500 | 未预期的服务端异常 |
| 502 | 聊天模型调用失败或无有效回答 |
| 503 | AI 会话容量、限流服务、知识导入或健康检查暂不可用等 |

### 错误由谁生成

1. 进入 Controller 前认证失败：`SecurityConfig` 中的 `AuthenticationEntryPoint` 返回 `401`，带 `WWW-Authenticate: Bearer`，提示 `未登录或登录凭证已失效，请重新登录`。
2. 安全授权拒绝：`AccessDeniedHandler` 返回 `403`，提示 `没有权限执行此操作`；例如 Viewer 或 Operator 请求 `/api/users`。
3. Service 主动抛出 `ResponseStatusException`：`GlobalExceptionHandler` 保留状态和原因；没有有效原因时使用 `请求处理失败`。
4. `@Valid` 校验失败：选取第一条有效字段提示，默认 `提交的数据不符合要求`，通常返回 `400`。
5. 其他父类处理的 MVC 异常：保留其状态码，使用 `请求无法处理，请检查地址、请求方式和输入内容`，5xx 使用通用服务器提示。
6. 未预期异常：记录日志，返回 `500` 和 `服务器内部异常，请稍后重试`。

## 10. 前端接入约定

`frontend/src/api/request.js` 提供：

```javascript
request('/auth/login', {
  method: 'POST',
  requiresAuth: false,
  body: { username, password },
})
```

- 参数为 `path` 和 `options` 两个参数，不是单个含 `url` 的对象。
- 默认 `GET`、默认 `requiresAuth=true`。公开注册和登录显式设置 `false`。
- 基础地址取 `VITE_API_BASE_URL`，默认 `/api`；本地 Vite 代理转发到 `BACKEND_URL`，缺省为 `http://localhost:8080`。
- 有 `body` 时自动 JSON 序列化；需要认证时从 Pinia 读取 Token 并添加 Bearer 请求头。
- 成功时解析并返回 JSON。AI 会话删除返回空正文和 `204`，请求函数返回 `null`。
- 失败时读取后端 `message` 并保留可用的业务错误 `code`。没有可用提示时使用 HTTP 状态提示。成功响应含无法解析的非空内容时提示数据格式错误。
- 受保护请求返回 `401` 且当前仍使用本次请求的 Token 时，清空 Pinia 并跳转 `/login`。旧请求不清除后来重新登录得到的新 Token。
- 登录接口的 `401` 只展示后端提示，不执行受保护请求的退出逻辑。
- 前端的 `isLoggedIn` 只检查本地 Token 是否存在；真正有效性由后端验证。首页只展示本地资料，尚未发出受保护请求时不会自动发现 Token 过期。

## 11. 手动验收清单

以下是应执行的验证场景，不表示每次文档更新都已在真实数据库执行：

- 新账号注册返回 201；重复账号返回 409；非法字段返回 400。
- 正确账号密码返回 Token 和用户资料；错误密码返回 401；停用账号返回 403。
- 有效 JWT 调用 `/me` 返回用户 ID；不携带或篡改 Token 返回 401 和 JSON 提示。
- 用户列表：Admin 和 Admin + Operator 返回 200，Viewer、Operator 返回 403，无有效 Token 返回 401；响应不含密码哈希。
- 角色修改：至少一个合法角色、禁止自改、未变化不增加版本；成功替换后旧 JWT 返回 401，新登录得到的 JWT 按新角色授权。
- Admin 登录跳转 `/admin`，能加载/搜索用户和确认角色修改；普通用户没有管理入口，直接打开该路由会返回首页。
- 前端注册成功进入登录页；登录成功进入首页；退出后访问首页回到登录页。
- 参数错误、业务异常、安全拒绝均有 `message`；未知服务器异常不暴露内部细节。
- 库存批量预览后添加或删除操作，页面须重新预览。预览盘点后由另一事务变更同一库存，再确认时应收到 `INVENTORY_PREVIEW_STALE`，整批无变更。
- 成功执行后使用同一请求编号和业务内容重试，应返回原流水。测试库中另验收出库竞争、批次回滚与入库和停用竞争。

已有自动测试和已知覆盖边界见 [README](../README.md#4-验证命令)。

## 12. 商品、仓库与库存接口

所有接口要求登录。商品、仓库及库存写操作要求 `operator`；批量预览只读，所有登录用户均可调用，最终批量执行仍要求 `operator`。

| 方法 | 路径 | 用途 |
|---|---|---|
| GET | `/api/products` | 商品分页，支持 `keyword`、`enabled`、`page`、`size` |
| POST | `/api/products` | 新增商品 |
| PUT | `/api/products/{id}` | 编辑商品 |
| PATCH | `/api/products/{id}/status` | 启用或停用商品 |
| GET | `/api/warehouses` | 仓库分页，支持 `keyword`、`enabled`、`page`、`size` |
| POST | `/api/warehouses` | 新增仓库 |
| PUT | `/api/warehouses/{id}` | 编辑仓库 |
| PATCH | `/api/warehouses/{id}/status` | 启用或停用仓库 |
| GET | `/api/inventory` | 当前库存分页，支持 `keyword`、`warehouseId`、`lowStock`、`page`、`size`。启用商品与启用仓库间无库存记录的组合按零显示 |
| POST | `/api/inventory/transactions` | 执行一条库存操作。盘点需要预览版本 |
| GET | `/api/inventory/transactions` | 流水分页与筛选 |
| POST | `/api/inventory/operations/preview` | 校验并预览 1～100 条操作，不修改库存 |
| POST | `/api/inventory/operations/batch` | 用户确认后批量执行，全部成功或全部回滚 |

流水筛选参数包括 `type`、`productId`、`warehouseId`、`operatorId`、`from`、`to`、`page`、`size`。`from` 为包含边界，`to` 为不包含边界，时间使用 ISO-8601，例如 `2026-11-01T00:00:00Z`。

商品新增和编辑接收 `sku`、`name`、`unit`、`safetyStock`，四项均必填。文本长度分别最多 64、100、20 字符。安全库存非负，最多 16 位整数和 3 位小数。仓库新增和编辑接收必填的 `code`、`name`、`address`，分别最多 64、100、255 字符。启停接口接收 `{"enabled":false}`。商品已有流水时不能变更单位，商品或仓库有正库存时不能停用。

批量预览与执行使用 `operations` 数组。以下是从预览取得版本 `7` 后的批量执行示例。

```json
{
  "operations": [
    {
      "requestId": "ae29fc7f-f915-42da-8bc6-37db83d754a2",
      "type": "ADJUSTMENT",
      "productId": 1,
      "warehouseId": 1,
      "quantity": 97,
      "reason": "月末实盘复核",
      "note": "盘点单 C-001",
      "expectedInventoryVersion": 7
    }
  ]
}
```

单条执行直接提交数组中一个操作对象。`type` 为 `STOCK_IN`、`STOCK_OUT` 或 `ADJUSTMENT`。入库、出库数量须为正，盘点填写非负的最终实盘量。数量最多 16 位整数和 3 位小数，原因必填且最多 200 字符，备注可选且最多 500 字符。

预览返回整体 `valid` 及每条操作的 `valid`、`error`、`beforeQuantity`、`projectedAfterQuantity`、`inventoryVersion` 等。版本取预览首次读取该商品与仓库组合时的库存行版本。同组合的操作按提交顺序计算预计余额，共用同一个初始版本。有效组合尚无库存行时版本为 `-1`。引用或数量校验失败、未读取库存时版本为 `null`。

执行 `ADJUSTMENT` 时将相应预览的 `inventoryVersion` 原样传为 `expectedInventoryVersion`。预览、入库、出库均可省略此字段。新盘点缺少版本或版本已变化时返回 `409` 与 `{"message":"<提示>","code":"INVENTORY_PREVIEW_STALE"}`，批量执行整批回滚。核对后续收发和实盘记录，重新预览并确认后再提交。

每条操作使用独立且稳定的 `requestId`。已执行的相同业务内容先按请求编号返回原流水，即使库存版本随后变化。类型、商品、仓库、数量、原因或备注不同则返回 `409`，同一批次不得出现重复编号。执行结果未知时保留原批次与原编号重试。单条执行返回流水对象，批量执行返回 `{"status":"COMPLETED","transactions":[...]}`。AI 使用边界见 [AI_BOUNDARIES.md](AI_BOUNDARIES.md)。

## AI 连续问答（2026-11-18 新增）

`POST /api/ai/chat`，需要有效登录 Token，任何已认证角色均可使用。
使用 `Content-Type: application/json`，首次请求为 `{"message":"查询SKU-1库存"}`，
成功返回 `{"reply":"模型回答","inventoryLookups":[],"conversationId":"服务端生成的UUID","inventoryDraft":null,"inventorySearches":[]}`。
后续请求发送 `{"message":"哪些仓库低库存？","conversationId":"上一轮返回的UUID"}`。
`conversationId` 可省略或为null，表示新建对话；非空时必须为小写标准UUID。
`message` 必须为非空白字符串，最多 2000 个 Java 字符；
校验失败返回 400，未认证返回 401。客户端不能指定模型、系统提示词或其他用户身份。

后端默认启用 DeepSeek `deepseek-flash`，启动前必须设置 `DEEPSEEK_API_KEY`，无需启用额外 profile。
AI 配置统一位于 `application.yaml`，密钥从环境变量读取，不写入配置文件。上游调用异常或空回答返回 502，响应只包含简短 `message`，
不暴露供应商异常正文。具体启动配置见 README。

对话按 JWT 用户ID与会话UUID隔离，客户端不能指定所属用户。未知、过期或其他用户的会话返回404；
同一会话正在处理时返回409。保留最近最多5轮成功问答、12000字符，历史回答最长保留4000字符；
失败请求不保存，不记录工具响应明细。闲置30分钟过期并在后续访问时清理，全局最多256个会话，
容量满时新建返回 503。后端重启清空会话，客户端需新建对话。聊天可使用只读知识检索并返回待确认的库存草稿，库存写入由用户通过独立执行接口确认。
提供只读工具 `queryInventoryBySku(sku, page)`，只接受保留的用户历史消息或本次输入中出现的 SKU，精确区分大小写，
通过 InventoryService 查询；每页最多20条，单次问答最多4次工具调用。

`inventoryLookups` 是后端记录的工具结果数组，不由模型生成，包含 `sku`、`status`、
`message`、`inventory`（标准分页对象）和 `queriedAt`。分页明细沿用 InventoryResponse。
状态为 FOUND、NOT_FOUND、DISABLED 或 INVALID_SKU；FOUND 但分页总数为0表示没有启用仓库。
启用商品与启用仓库间无库存记录时按0展示。页码超出范围提示重新查询，不推算全仓总量。
模型未调用工具时结果数组为空；文字回答不能替代数据库结果，也不代表业务操作执行成功。
此接口会产生模型 API 费用。

`DELETE /api/ai/conversations/{conversationId}` 删除当前登录用户的上下文，返回204。
不存在或属于其他用户的编号均不操作并返回204；正在处理的本用户会话返回409；未认证返回401。
前端新建对话成功后清空会话编号与本页记录，下次POST不携带旧编号。

### AI 库存操作草稿（2026-11-19 新增）

聊天新增只读工具 `proposeInventoryOperations(operations)`，每轮最多接受一次批次，重复调用返回同一草稿，
与查询工具共享每轮最多 4 次工具调用限制。每批 1–20 条，字段为 `sku`、`warehouseCode`、
`type`（STOCK_IN / STOCK_OUT / ADJUSTMENT）、`quantity`、`reason`、`note`。
原因未提供时模型使用“AI辅助库存操作”，备注可为空；盘点数量为最终实际库存。
`sku` 可填写商品 SKU 或名称，`warehouseCode` 可填写仓库编码或名称。AI 可结合保留的对话上下文理解自然表达、连写数量和补充信息，不要求名称或编码原样出现在当前消息中。
后端优先按完整编码匹配，未找到时按编码（忽略大小写）或名称包含关系匹配真实记录，名称包含关系支持双向匹配，例如“墨尔本中心仓库”可匹配“墨尔本中心仓”。每类查询最多返回 2 个候选；多项匹配时列出候选并要求选择，不接受模型生成的业务 ID。
模型候选由 InventoryDraftService 解析真实 ID，并校验启用状态、必填字段、数量精度及长度。
这不是库存余额预览，也不写数据库。

响应新增 `inventoryDraft`，未调用工具时为 null；调用后为：

```json
{
  "items": [{
    "operation": {
      "requestId": "11111111-1111-1111-1111-111111111111",
      "type": "STOCK_IN", "productId": 1, "warehouseId": 2,
      "quantity": 20, "reason": "采购到货", "note": null
    },
    "sku": "LAPTOP-001", "productName": "笔记本", "unit": "台",
    "warehouseCode": "MEL-01", "warehouseName": "墨尔本仓"
  }],
  "unresolvedItems": []
}
```

`items` 是后端解析结果，`unresolvedItems` 是校验失败说明。前端有未解决项时不加入该轮任何候选，
可结合上下文补充信息后重新生成该批次。所有已登录角色可生成草稿，执行仍只允许 operator。
校验分别指出商品或仓库未找到、存在多项匹配、已停用，不自动创建或启用记录。草稿展示匹配后的真实名称和编码，供用户人工核对。
存在未解决项时，`reply` 由后端使用校验结果生成，明确本轮未加入列表、未执行，并只要求补充缺失信息或选择对应记录，无需重复完整指令。
示例仅作格式参考，不保证示例编码存在；页面使用括号占位符提示填写实际商品和仓库信息。
前端加入待确认列表时生成自己的稳定 requestId，最多组合 100 条；原始模型文本不会被解析为执行请求。
编辑仅限提交前，任何修改使预览失效；预览调用现有 `POST /api/inventory/operations/preview`。
预览通过并由用户点击确认后，调用 `POST /api/inventory/operations/batch`。盘点附带预览版本。后端重新校验，以 JWT 确定操作人，并在同一事务中写入库存和流水。AI 没有执行工具，发送“确认”不触发写操作。
收到 `INVENTORY_PREVIEW_STALE` 后保留草稿并重新预览。执行结果未知时保留原批次和请求编号，按原请求重试或核对流水后放弃草稿。执行成功后清空草稿。
不新增表或执行接口，不支持 AI 修改商品/仓库或历史流水。

### AI 商品关键词查询与近似结果（2026-11-19）

新增只读工具 `searchInventory(keyword, warehouseReference, lowStock, page)`：

- `keyword`：商品名称、SKU 片段或最多 3 个空格分隔关键词，全部匹配；可空以列出当前仓库商品。
- `warehouseReference`：仓库名称或编码，可空以查全部启用仓库；名称使用既有双向包含匹配，每次最多 2 个候选。
- `lowStock`：boolean，true 只查低库存；`page` 从 0 开始，每页固定 20 条。

关键词使用 NFKC、英文小写和“英寸 → 寸”归一，数据库去除常见空格后匹配；SQL 使用参数化的字面片段查询，
百分号与下划线不会作为通配符。未命中全部关键词时，自动按关键词内相邻两字符片段匹配商品名称或 SKU，
至少命中一半片段以减少偶然关联，并按命中片段数量降序、SKU 和仓库编码排序，仍保留仓库、低库存和分页条件。近似候选不是精确命中，需人工核对规格。
这不是任意语义检索，不保证所有同义词或错别字均有结果；不将整个商品目录送入模型。

聊天响应新增 `inventorySearches` 数组，由后端记录本轮工具返回的数据，包含：
`keyword`、`warehouseReference`、`status`、`message`、`inventory`（标准 InventoryResponse 分页）、
`warehouseCandidates`（最多 2 个 `code/name/enabled` 候选）和 `queriedAt`。无调用时为空数组。
状态包括 FOUND、APPROXIMATE_MATCH、NO_MATCH、WAREHOUSE_NOT_FOUND、AMBIGUOUS_WAREHOUSE、WAREHOUSE_DISABLED、INVALID_QUERY。
关键词或仓库输入最多 100 个字符；负页码沿用参数错误处理。未找到、停用或歧义仓库不执行库存明细查询。
每轮仍与其他工具共享最多 4 次调用限制。

前端统一展示真实查询表格，APPROXIMATE_MATCH 显示近似标记，保留原问题和后端说明，不能把近似结果声称为符合原条件。
启用商品/仓库之间无库存记录按 0 展示，NO_MATCH 不表示零库存。搜索结果可用于用户选定后的操作草稿，
只有查询不写入库存；近似候选不能由 AI 自动选定执行。

### AI 按用户限额（2026-11-19）

`POST /api/ai/chat` 默认按已验证 JWT 的用户 ID 限制每 60 秒 10 次、每 24 小时 100 次。
两个固定窗口从首次获准请求开始，存于 Redis，跨后端实例共享；与对话编号无关，新建对话或重新登录不会绕过额度。
AI 已启用且请求通过参数验证后、分配对话前检查并扣次数；无效或忙碌会话、模型失败等均不退款。
未登录、请求参数不合法、AI 未启用不扣次数；同一请求内的模型工具往返/供应商重试不另计。

超额返回 `429`，保留 `{"message":"AI 调用次数已达上限…"}` 错误结构，并附
`Retry-After: <等待秒数>`，取所有已耗尽窗口所需等待的最大值。拒绝请求不会增加任何窗口计数或延长过期时间。
Redis 连接失败或返回无效校验结果时返回 `503`、`{"message":"AI 次数校验暂不可用，请稍后重试"}`，不调用模型。
会话删除、普通业务读写不扣 AI 次数。额度及 Redis 配置见 README。

### 业务知识导入与诊断（2026-11-19）

以下两个接口均要求有效登录且包含 `admin` 角色；未登录返回 401，其他角色返回 403。普通登录用户通过已有 `/api/ai/chat` 使用知识检索工具，不直接调用管理接口。

`POST /api/knowledge/reindex?force=false`：无正文，导入后端打包的业务 Markdown。成功返回 `{"status":"INDEXED","chunks":66,"revision":"<内容版本SHA-256>"}`；同版本重复调用返回 `UNCHANGED`。`force=true` 强制重建；导入失败或禁用时返回 503，正文沿用 `{"message":"..."}`。仅修改独立知识索引，不写商品、仓库、库存和流水。数据库事务保证索引替换失败时不留下部分新索引。大批量导入可能耗时，不应暴露给匿名请求。

`POST /api/knowledge/search`：正文 `{"query":"盘点数量是最终数还是差额？"}`，问题必填、最多 500 字符。返回 `{"status":"FOUND","message":"...","passages":[{"source":"04-盘点与差异处理.md","ruleId":"KB-COUNT-001","content":"<规则原文>"}]}`。
诊断状态包括 `FOUND`、`NO_MATCH`、`NOT_INDEXED`（未导入或版本过期）、`UNAVAILABLE`、`DISABLED`、`INVALID_QUERY`；诊断请求本身成功处理时为 HTTP 200，非法请求正文由 Validation 返回 400。

聊天新增只读 `searchBusinessKnowledge` 工具，与其他工具共享每轮最多 4 次调用和用户聊天额度。检索只提供规则参考，实时数量仍从库存工具取得。`AiChatResponse` 字段保持原结构；`reply` 末尾追加“本轮检索资料”及实际返回的文件名、规则编号（表示本轮召回来源，不保证每个片段均支持回答中的每句话）。无有效片段时追加依据不足提示。
