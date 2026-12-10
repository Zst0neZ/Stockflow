# StockFlow 开发协作说明

本文件适用于当前仓库及其子目录。默认用中文沟通，代码标识符沿用项目已有英文命名。

## 项目位置与事实依据

- Git 仓库根目录为 `Stockflow/`，它的上级 `stockflow_project/` 是工作区目录。以下命令均以 Git 仓库根目录为起点。
- 修改前检查 `git status --short`，保留已有修改和未跟踪文件；不要覆盖、清理或提交与本次任务无关的内容。
- 先阅读相关代码和文档。`README.md` 说明启动方法，`docs/PRD.md` 说明产品目标，`docs/API.md` 说明接口，`docs/DATABASE.md` 说明数据库，`docs/AI_BOUNDARIES.md` 说明应用内 AI 的业务边界。
- 当前行为以代码和测试为依据，目标数据库状态以 Flyway 历史为依据。发现文档差异时同步受影响的说明。

## 技术栈与目录

- `backend/`：Java 21、Spring Boot、Spring Security、Spring Data JPA、Validation、Flyway，使用 Maven Wrapper。
- `backend/src/main/java/com/stockflow/backend/`：按 `auth`、`user`、`role`、`product`、`warehouse`、`inventory` 等业务包组织；共享错误和分页位于 `common`，认证配置位于 `config`。
- `backend/src/main/resources/db/migration/`：Flyway SQL 迁移。
- `backend/src/test/java/`：JUnit 测试和 Spring 集成测试。
- `frontend/`：Vue 3、JavaScript、Vite、Vue Router、Pinia、Bootstrap；Node 版本以 `package.json` 的 `engines` 为准，依赖安装使用 `npm ci`。
- `frontend/src/api/`：请求封装与业务 API；`stores/`：状态；`router/`：路由与守卫；`views/`：页面；`__tests__/`：Vitest 测试。
- `docker-compose.yaml`：启动 PostgreSQL 17 和仅绑定回环端口的 Redis。`knowledge` profile 提供独立的 pgvector 数据库。前后端在宿主机单独启动。

## 实现约定

- 延续现有结构：Controller 处理请求与认证上下文，Service 负责业务和事务，Repository 负责持久化；接口使用 Request/Response DTO，避免直接暴露实体和密码哈希。
- 前端业务请求复用 `src/api/request.js`，保持现有 Token、401 处理和错误消息约定。认证状态由 Pinia 管理；未经任务要求不要改变存储方式。
- 以现有配置为准保持格式；前端使用两空格缩进。避免为局部修改重排整个文件或引入新的 UI、请求、状态管理框架。
- 不为简单改动增加无关依赖或抽象；更新依赖时同步相应锁文件。

## 权限和库存约束

- 服务端必须独立验证权限，前端按钮和路由守卫不能替代服务端检查。角色编码为小写 `admin`、`operator`、`viewer`，不自动继承；不要假设 Admin 自动拥有 Operator 权限。
- 保持账号启用检查、`authVersion` 失效机制、自改角色限制和最后启用管理员保护。变更认证或授权时补充相关回归验证。
- 库存数量使用 `BigDecimal` 和数据库规定的精度；保留非负库存、停用商品/仓库校验、`requestId` 幂等校验、并发锁及固定锁定顺序。
- 执行新盘点时校验预览返回的库存版本。已成功操作按原请求编号重试时先处理幂等结果。库存执行与商品、仓库启停及商品单位修改共用基础资料行锁。
- 库存变动与正式流水在同一事务执行；批量操作必须全部成功或全部回滚。历史流水不可通过普通业务接口修改或删除。
- 应用内 AI 库存功能遵循 `docs/AI_BOUNDARIES.md`：生成候选建议、后端预览、用户明确确认、后端重新校验、Service 事务执行；不能绕过此流程直接写库或调用 Repository。该规则针对业务数据操作，不禁止正常开发后端代码。

## 数据和配置

- 数据库结构变更新增唯一递增版本的 Flyway 迁移；不要随意改写已应用迁移，或通过清库、重建卷解决迁移冲突。
- `.env`、数据库密码、JWT 密钥、有效 Token 不得写入源码、日志、文档或提交；示例使用占位值。`VITE_` 变量会暴露给浏览器，不能保存秘密。
- `docker compose up -d` 启动 PostgreSQL 和 Redis；`docker compose down` 停止并保留数据。不要在普通开发或测试中使用 `down -v`。
- 不自动导入 `docs/stockflow_demo_data.sql`、修改真实业务数据或提升账号权限；这些操作需有对应任务授权。

## 验证命令

根据修改范围选择验证；仅修改说明文档时核对路径和命令即可，无需运行应用测试。

后端无数据库测试：

```bash
cd backend
./mvnw -Dtest=GlobalExceptionHandlerTest,SecurityErrorResponseTest,SecurityRoleAuthorizationTest,UserControllerSecurityTest,UserRoleUpdateTest,UserTokenValidatorTest test
```

后端全量测试（需要配置应用环境变量和可用数据库）：

```bash
cd backend
./mvnw test
```

`BackendApplicationTests` 加载应用上下文；`InventoryConcurrencyIntegrationTest` 会实际插入和删除测试数据。数据库测试应连接专用测试数据库，不能默认使用开发或生产业务库。修改库存并发、幂等或事务逻辑时，应验证真实 PostgreSQL 行为，不能仅用 Mock 测试替代。

前端测试和构建：

```bash
cd frontend
npm run test:unit -- --run
npm run build
```

`npm run lint` 和 `npm run format` 会修改文件，不是只读检查；执行后核对 diff，避免产生无关格式改动。需要只读检查时使用：

```bash
cd frontend
npx oxlint .
npx eslint .
```

## 文档与交付

- 接口变化更新 `docs/API.md`；数据库变化更新 `docs/DATABASE.md`；产品目标变化更新 `docs/PRD.md`；启动或验证方式变化更新 `README.md`。避免重复维护同一份说明。
- 完成后说明改了什么、验证结果以及尚未解决的问题。未运行或因环境失败的验证要如实列出，不将 Mock 测试描述为数据库验证。
