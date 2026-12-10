# StockFlow 当前数据库设计

更新日期为 2026-12-02。本文依据仓库中的 Flyway SQL、JPA 实体和业务代码说明结构与约束。运行环境的实际版本以各自的 Flyway 历史为准。

业务库按 V1～V3 迁移。接口字段见 [API.md](API.md)，产品规划见 [PRD.md](PRD.md)。

## 1. 当前范围与维护原则

- 数据库：PostgreSQL，Compose 使用 `postgres:17-alpine`。
- 迁移定义七张业务表。V1 定义 `users`、`roles`、`user_roles`，V2 定义 `products`、`warehouses`、`inventory`，V3 定义 `inventory_transactions`。
- Flyway 还会维护 `flyway_schema_history` 迁移历史表，它不是业务表，具体列由 Flyway 管理，不在这里重复定义。
- 数据库结构以版本化迁移脚本为依据；本文说明字段含义和约束，不复制整份 DDL。
- `spring.jpa.hibernate.ddl-auto=validate`：Hibernate 校验实体与数据库映射，不自动建表或改表。
- `spring.flyway.enabled=true`：应用启动时由 Flyway 执行尚未应用的迁移。

## 2. 表关系

| 表 | 主键 | 作用 |
|---|---|---|
| `users` | `id` | 保存账号、密码哈希、显示资料和账号状态 |
| `roles` | `id` | 保存三个预置角色 |
| `user_roles` | `(user_id, role_id)` | 关联用户与角色，实现多对多关系 |
| `products` | `id` | 商品编码、名称、单位、安全库存阈值 |
| `warehouses` | `id` | 仓库编码、名称、地址、启用状态 |
| `inventory` | `id` | 商品在指定仓库中的数量和并发版本，商品/仓库组合唯一 |
| `inventory_transactions` | `id` | 每笔库存变动与请求编号，关联商品、仓库和操作用户 |

`user_roles.user_id` 指向 `users.id`；`user_roles.role_id` 指向 `roles.id`。一个用户可以有多个角色，一个角色可以分配给多个用户。当前关联表没有“每个用户至少一个角色”的数据库约束；注册逻辑会分配一个 `viewer`。

## 3. users：用户表

| 字段 | PostgreSQL 类型 | 可空 | 默认值/生成方式 | 含义 |
|---|---|---|---|---|
| `id` | bigint | 否 | `GENERATED ALWAYS AS IDENTITY` | 自增主键；JPA 对应 `Long` |
| `username` | varchar(50) | 否 | 无 | 唯一账号 |
| `password_hash` | varchar(100) | 否 | 无 | BCrypt 密码哈希，不存明文密码 |
| `display_name` | varchar(50) | 否 | 无 | 显示名称 |
| `enabled` | boolean | 否 | true | 账号是否启用 |
| `auth_version` | bigint | 否 | 0 | 安全版本字段，角色实际变更时增加，每次 JWT 认证与 Token 比较 |
| `created_at` | timestamptz | 否 | current_timestamp | 创建时间；JPA 对应 `Instant` |
| `updated_at` | timestamptz | 否 | current_timestamp | 最后更新时间；JPA 对应 `Instant` |

### 约束

| 名称 | 规则 |
|---|---|
| 主键 | `id` 唯一且非空 |
| `uk_users_username` | `username` 唯一 |
| `ck_users_username` | `length(trim(username)) > 0` |
| `ck_display_name` | `length(trim(display_name)) > 0` |
| `ck_users_auth_version` | `auth_version >= 0` |

数据库没有强制账号为 4～16 位字母数字等格式，这是 API 的 `RegisterRequest` 校验。直接写数据库不会自动经过这些请求校验。

`trim()` 仅用于检查不是空白，不会自动修改保存的数据。当前没有账号统一小写或不区分大小写的唯一约束设计；不要把 `Demo` 与 `demo` 当作应用已经统一规范化的同一账号。

### 时间维护

`User` 实体通过 JPA 生命周期方法维护时间：

- `@PrePersist`：插入前将 `createdAt`、`updatedAt` 设置为当前 `Instant`。
- `@PreUpdate`：更新前将 `updatedAt` 设置为当前 `Instant`。

SQL 中的 `DEFAULT current_timestamp` 主要在插入时未提供值时生效，不是自动更新时间的触发器。直接执行 SQL UPDATE 不会因为这个默认值自动刷新 `updated_at`。

`timestamptz` 保存时间点，查询显示会受数据库会话时区影响，不保留原始时区名称。

## 4. roles：角色表

| 字段 | PostgreSQL 类型 | 可空 | 默认值 | 含义 |
|---|---|---|---|---|
| `id` | bigint | 否 | 无 | 主键，手动指定，不是自增 |
| `code` | varchar(30) | 否 | 无 | 唯一角色编码 |
| `name` | varchar(50) | 否 | 无 | 角色显示名称 |

约束：

- `id` 为主键。
- `code` 有唯一约束，编码必须是 `admin`、`operator`、`viewer` 之一，由 `ck_roles_code` 限制。
- `name` 必须满足 `length(trim(name)) > 0`，由 `ck_roles_name` 限制。

V1 迁移初始化以下记录：

| id | code | name |
|---|---|---|
| 0 | admin | 管理员 |
| 1 | operator | 库存操作员 |
| 2 | viewer | 查看者 |

初始化的是角色，不是用户。当前迁移不会创建管理员账号或演示账号。注册用户默认关联 `viewer`，API 和 JWT 中角色编码使用上述小写值。

角色记录和关联已实现，JWT 的角色也已转换为 Security 权限；用户列表及角色修改接口仅允许 Admin。`admin` 不自动继承 `operator` 权限。当前第一个 Admin 由开发者在 `user_roles` 中为指定账号关联 `roles.code='admin'`；不要直接把共享的 `viewer` 角色记录改名为 `admin`。修改后重新登录生成新 Token，数据库结构无需变化。

## 5. user_roles：用户角色关联表

| 字段 | PostgreSQL 类型 | 可空 | 含义 |
|---|---|---|---|
| `user_id` | bigint | 否 | 用户 ID，关联 `users.id` |
| `role_id` | bigint | 否 | 角色 ID，关联 `roles.id` |

| 名称 | 规则 |
|---|---|
| `pk_user_roles` | `(user_id, role_id)` 联合主键，禁止同一关联重复出现 |
| `fk_user_roles_user` | `user_id` 外键指向 `users.id` |
| `fk_user_roles_role` | `role_id` 外键指向 `roles.id` |
| `idx_user_roles_role_id` | `role_id` 普通索引，用于按角色反查关联 |

联合主键的索引同时支持以 `user_id` 为前导的查找，不需要因为没有单独 `user_id` 索引就认为缺少用户方向索引。

外键没有配置 SQL `ON DELETE CASCADE`；存在关联时，直接删除被引用的用户或角色会受到外键约束。当前 JPA 也没有在该关联中配置删除级联。

JPA 中 `User.roles` 使用 `@ManyToMany(fetch = FetchType.LAZY)` 和 `@JoinTable` 映射此关系。`User` 是维护关联的一方，当前 `Role` 实体没有反向集合。

## 6. 当前业务如何写入和读取

### 注册

`AuthService.register()` 在 `@Transactional` 事务中：

1. 按 `username` 检查是否已存在。
2. 检查密码字节长度，查询编码为 `viewer` 的角色。
3. BCrypt 哈希密码，创建启用状态为 true、安全版本为 0 的用户。
4. 将角色加入用户的 `roles` 集合。
5. 保存用户，由 JPA 写入用户记录和关联记录。

任何一步失败都不应提交部分注册数据。角色缺失会导致注册失败，不会在注册时自动创建角色。数据库唯一约束负责最终禁止并发重复账号，但当前竞争异常尚未转换为专门的业务响应，见 API 文档。

### 登录

`AuthService.login()` 在事务中按账号查询用户，检查启用状态、匹配 BCrypt 密码、读取角色，生成 JWT 和返回资料。事务保证读取懒加载角色时会话仍有效。

当前登录不会新增登录记录、刷新 Token 记录或服务端 Session 表，也没有更新最后登录时间的逻辑。

### 后续 JWT 请求

安全过滤器验证 JWT 后，通过 `UserTokenValidator` 查询 `users`，检查用户存在、启用状态及安全版本是否相等。角色权限来自已验证的 JWT，不在每次普通请求中读取 `user_roles`。用户列表在授权后使用 `@EntityGraph(attributePaths = "roles")` 读取用户及关联角色。

数据库中停用/删除用户，或增加 `auth_version`，会让旧 JWT 在后续请求中被拒绝。仅手动改 `user_roles` 而不更新版本，不会自动撤销该用户已有 JWT；手动维护需同步递增安全版本并重新登录。启用、角色或版本的变化不会强制中止已经进入业务处理的请求。

### 管理员修改角色

`PUT /api/users/{userId}/roles` 调用 `UserService.updateRoles()`，在写事务中：

1. 检查是其他用户，且角色非空、合法、不重复。
2. 对预置 `roles.code='admin'` 记录使用 `PESSIMISTIC_WRITE` 锁，串行化应用内角色修改及最后管理员检查。
3. 使用 `findByIdForUpdate()` 锁定操作者和目标用户，在数据库中重新确认操作者启用且具有 Admin。
4. 角色相同则返回，不修改版本；必要时通过 `countEnabledAdmins()` 检查最后管理员保护。
5. `User.replaceRoles()` 替换关联集合，并通过 `Math.incrementExact()` 递增 `authVersion`；JPA 在同一事务中持久化关联和版本，失败回滚。

此操作不新增表或字段，不需要更改 V1 或新建迁移。当前不允许自改角色；账号启停、密码修改及服务端退出 API 尚未提供。数据库锁的实际并发效果仍需 PostgreSQL 集成测试验证，Repository 替身测试不能验证 SQL 锁行为。

## 7. products：商品表（V2）

| 字段 | PostgreSQL 类型 | 规则与含义 |
|---|---|---|
| `id` | bigint | 自动生成的主键 |
| `sku` | varchar(64) | 必填、唯一、非空白、不允许首尾空格，区分大小写 |
| `name` | varchar(100) | 必填且非空白，商品名称 |
| `unit` | varchar(20) | 必填且非空白，计量单位 |
| `safety_stock` | numeric(19,3) | 必填、默认 0、非负且不能为 NaN，低库存阈值而非实际数量 |
| `enabled` | boolean | 必填，默认 true |
| `created_at` | timestamptz | 必填，插入时默认当前时间 |
| `updated_at` | timestamptz | 必填，插入时默认当前时间 |

一条记录代表一种 SKU。`inventory.product_id` 和 `inventory_transactions.product_id` 外键引用该表。商品 API 拒绝超过三位小数的安全库存输入，PostgreSQL 直接赋值可能舍入。应用通过 JPA 维护 `updated_at`。

Java 实体为 `com.stockflow.backend.product.Product`，`safetyStock` 使用 `BigDecimal`，时间使用 `Instant`，启用状态默认 true。JPA 通过 `@PrePersist` 和 `@PreUpdate` 维护时间。请求和业务校验由 DTO 和 Service 负责。

## 8. warehouses：仓库表（V2）

| 字段 | PostgreSQL 类型 | 规则与含义 |
|---|---|---|
| `id` | bigint | 自动生成的主键 |
| `code` | varchar(64) | 必填、唯一、非空白、不允许首尾空格，区分大小写 |
| `name` | varchar(100) | 必填且非空白，仓库名称 |
| `address` | varchar(255) | 必填且非空白，实际地址 |
| `enabled` | boolean | 必填，默认 true；停用不删除记录 |
| `created_at` | timestamptz | 必填，插入时默认当前时间 |
| `updated_at` | timestamptz | 必填，插入时默认当前时间 |

命名约束为 `uk_warehouses_code`、`ck_warehouses_code`、`ck_warehouses_name`、`ck_warehouses_address`。名称和地址不要求唯一；同一地址可以有不同仓库编码。`inventory.warehouse_id` 外键引用该表；没有更新时间触发器。

Java 实体为 `com.stockflow.backend.warehouse.Warehouse`，字段长度与 V2 对应，启用状态默认 true；同样通过 JPA 生命周期维护时间，没有反向库存集合。

商品与仓库是多对多的业务关系，由 `inventory` 保存 `product_id`、`warehouse_id` 和 `quantity`，并限制组合唯一。`inventory` 意为“库存”，是有数量等业务属性的关联实体，不是“虚拟实体”；可以用业务名称而不必命名为 `product_warehouses`。

有正库存时禁止停用商品或仓库，商品已有流水时禁止变更单位。库存执行、商品及仓库启停、商品修改单位使用对应基础资料行锁，持锁后检查规则。

## 9. inventory：当前库存表（V2）

| 字段 | PostgreSQL 类型 | 规则与含义 |
|---|---|---|
| `id` | bigint | 自动生成的主键 |
| `product_id` | bigint | 必填，外键引用 `products.id` |
| `warehouse_id` | bigint | 必填，外键引用 `warehouses.id` |
| `quantity` | numeric(19,3) | 必填，默认 0，非负且不能为 NaN；当前实际数量 |
| `version` | bigint | 必填，默认 0，非负。用于并发控制及盘点预览校验 |
| `created_at` | timestamptz | 必填，插入时默认当前时间 |
| `updated_at` | timestamptz | 必填，插入时默认当前时间 |

`uk_inventory_product_warehouse` 限制同一个商品在同一个仓库只有一条库存记录。联合唯一约束支持商品方向查询，额外的 `idx_inventory_warehouse_id` 支持按仓库查询。外键没有删除级联，已有库存引用时不能直接删除对应商品或仓库。

各仓的当前数量保存在 `inventory`，商品总量可跨仓库求和。商品表的 `safety_stock` 是低库存阈值。查询启用商品和启用仓库组合时，未建库存行按零返回。实际数量严格小于阈值时标记为低库存。

Java 实体为 `com.stockflow.backend.inventory.Inventory`。通过两个 `@ManyToOne(fetch = LAZY, optional = false)` 关联商品和仓库，关联列 `updatable=false`，不提供变更组合或删除级联。新对象数量为 `BigDecimal.ZERO`，通过已有商品和仓库构造；对应记录应先存在，再持久化库存。

`version` 使用 `@Version Long`，由 JPA 初始化及维护。预览返回组合的初始版本，尚无库存行时返回 `-1`。执行盘点时在事务中比较预览版本与锁定的库存版本。批次内同组合的多条操作共用同一个初始版本。直接 SQL 更新不会自动递增版本或刷新时间。

## 10. inventory_transactions：库存流水表（V3）

| 字段 | PostgreSQL 类型 | 规则与含义 |
|---|---|---|
| `id` | bigint | 自动生成的主键 |
| `request_id` | uuid | 必填且唯一，用于幂等重试 |
| `product_id`、`warehouse_id`、`operator_id` | bigint | 必填，分别引用商品、仓库、操作者 |
| `type` | varchar(20) | `STOCK_IN`、`STOCK_OUT` 或 `ADJUSTMENT` |
| `before_quantity`、`after_quantity` | numeric(19,3) | 必填且非负 |
| `change_quantity` | numeric(19,3) | 必填且非零。变更后数量等于变更前数量加变化量 |
| `reason`、`note` | varchar(200)、varchar(500) | 原因必填且非空白，备注可空 |
| `created_at` | timestamptz | 必填，操作发生时间 |

流水索引包含商品与操作时间、仓库与操作时间、操作者。正式库存操作在同一事务更新当前库存并写入流水，批量执行失败时一起回滚。旧流水通过查询接口读取，录入错误通过新的库存操作纠正。

库存执行先锁定请求编号，对已执行的相同内容返回原流水。新操作按固定顺序锁定涉及的基础资料和库存行，再校验当前状态。基础资料行锁也保护尚无库存行的组合。

## 11. 连接、持久化与迁移

连接配置：

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/${POSTGRES_DB}
    username: ${POSTGRES_USER}
    password: ${POSTGRES_PASSWORD}
```

真实值放在本地环境变量中，不记录在文档。该地址适用于后端在宿主机运行、数据库通过 Compose 暴露 5432 的情况；后端将来放进容器后，需要重新设置连接主机。

Compose 命名卷为 `stockflow_postgres_data`，挂载到 PostgreSQL 17 容器的 `/var/lib/postgresql/data`；实际 Docker 卷名可能带 Compose 项目前缀。普通 `docker compose down` 保留数据。

`POSTGRES_DB`、`POSTGRES_USER`、`POSTGRES_PASSWORD` 用于镜像首次初始化空数据目录。已有数据卷时，仅修改 `.env` 不会自动重建库或更改已有用户密码。

### 后续改表方式

现有迁移：

| 版本 | 文件 | 内容 |
|---|---|---|
| V1 | `V1__create_initial_schema.sql` | 用户、角色、关联表及预置角色 |
| V2 | `V2__create_inventory_schema.sql` | 商品、仓库、当前库存及外键和唯一约束 |
| V3 | [`V3__create_inventory_transactions.sql`](../backend/src/main/resources/db/migration/V3__create_inventory_transactions.sql) | 库存流水、请求编号唯一约束、数量平衡、外键和索引 |

后端启动时执行目标业务库尚未应用的迁移。盘点确认复用 V2 的 `inventory.version`，流水幂等复用 V3 的请求编号约束。未来的业务表结构变更新增后续版本的迁移，已应用的脚本应保留原样。

目前不需要额外维护一份与 SQL 重复的“建表脚本文档”或数据库设计文件放进后端目录；本文集中说明结构，SQL 保持在后端的 Flyway 资源目录中。

## 12. 后续待实现

- 正式环境受控的管理员初始化。
- 密码修改及账号启停接口，并接入现有令牌失效机制。
- 服务端退出所需的令牌撤销存储，或其他明确的撤销方案。
- 同名账号并发注册的数据库冲突到业务响应的转换。

## Redis AI 限额计数（2026-11-19）

不新增 PostgreSQL 表或 Flyway 迁移。Redis 仅保存 AI 调用次数：
`stockflow:ai:quota:{用户ID}:minute`（60秒窗口）、`stockflow:ai:quota:{用户ID}:day`（24小时窗口）。
值为整数计数，TTL 从首次获准请求开始；Lua 原子校验两个窗口后同时增加，超额不增加、不延长窗口。
花括号为 Redis Cluster hash tag，保证同一用户的两个键位于同一槽；多个后端须连接同一 Redis 数据空间并使用一致配置。
计数不包含聊天正文、密钥或业务明细。正式库存和流水仍在 PostgreSQL；聊天上下文仍在后端内存。
本地 Compose 使用独立数据卷与 AOF everysec；正常重启保留计数，异常崩溃可能丢失尚未刷盘的更新，不作为计费账本。

## 独立业务知识向量库（2026-11-19）

Compose 的 `knowledge` profile 新增 `knowledge-postgres`（pgvector PostgreSQL 17），绑定 `127.0.0.1:5433`，数据库 `stockflow_knowledge` 和卷 `stockflow_knowledge_data`；原业务数据库不改变。后端手动配置知识库连接对象，不注册第二个全局 DataSource，避免影响业务 JPA/Flyway 自动配置。

独立迁移 `backend/src/main/resources/db/knowledge/V1__create_knowledge_index.sql` 只在知识库连接执行，有自己的 `flyway_schema_history`。V1 与业务库 V1 分属不同数据库/迁移路径，不冲突。

- `knowledge_vectors`：UUID 主键、规则原文 `content`、来源与规则编号等 `metadata` JSON、`vector(1024)` 向量；HNSW 余弦索引。需要 vector、hstore、uuid-ossp 扩展。
- `knowledge_index_state`：单行内容版本、片段数和导入时间。版本包含 Embedding 模型名称、维度及文档内容/更新时间；不包含聊天历史、库存或用户密码。

手动导入使用独立知识库事务与事务级 advisory lock；删除旧业务索引、插入新向量、更新状态全部成功才提交。读取时匹配当前打包文档版本，旧索引不回答新版本问题。模型标签指向的实际权重改变但名称不变时，管理员应使用 `force=true` 重建；维度改变必须新增适当迁移，不能沿用 1024 维列。运行时读取文档源于打包资源，更新 Markdown 后需重新构建。
