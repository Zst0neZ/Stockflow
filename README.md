# StockFlow

StockFlow 是一个正在开发的库存管理系统。当前已实现用户注册、账号密码登录、JWT 认证、管理员用户列表和角色修改 API，以及 Vue 登录、注册、首页和 Admin Dashboard；商品、仓库、库存操作等属于后续开发内容。

本文与 `docs/API.md`、`docs/DATABASE.md` 根据 2026-11-02 的仓库代码编写。它们描述当前实现，不代表 PRD 中所有目标均已完成。

## 1. 文档入口与维护范围

目前维护以下四份文档即可：

| 文档 | 当前是否必要 | 记录内容 |
|---|---|---|
| [README.md](README.md) | 必要 | 项目状态、运行方法、文档入口和验证命令 |
| [docs/PRD.md](docs/PRD.md) | 保留 | 产品目标、业务范围和验收标准；不是已实现功能清单 |
| [docs/API.md](docs/API.md) | 必要 | 当前接口、请求字段、认证、响应和错误规则 |
| [docs/DATABASE.md](docs/DATABASE.md) | 必要 | 当前表结构、关系、约束、角色初始化和迁移规则 |

现阶段不必另外建立独立的前端设计文档、权限设计文档、错误码字典、测试报告、部署手册或复杂架构文档。相关少量内容分别写在上述文档中，避免重复。出现复杂部署、独立模块或重要架构取舍时再拆分。

暂不手工维护第二份 OpenAPI 文档；当前没有配置 Swagger/OpenAPI 页面。以后接入自动生成的接口文档时，应统一维护入口，避免与 `API.md` 的字段说明重复。

`frontend/README.md` 目前是 Vue 模板说明；运行项目优先参考本文件，不必再维护一份相同的项目级说明。

修改规则：接口变化同步更新 `API.md`；新增数据库迁移同步更新 `DATABASE.md`；产品目标变化更新 PRD；启动方式变化更新 README。不要把 SQL 全文复制进文档，迁移脚本是数据库结构的依据。

## 2. 当前技术栈和实现边界

- 后端：Java 21、Spring Boot 4.1.2、Spring MVC、Spring Security、Spring Data JPA、Validation、Flyway。
- 数据库：PostgreSQL 17，由 Docker Compose 提供。
- 前端：Vue 3、JavaScript、Vite、Vue Router、Pinia、Bootstrap，使用浏览器 `fetch`；当前没有使用 Axios 或 Element Plus。
- V1 定义 `users`、`roles`、`user_roles`；V2 已合并定义 `products`、`warehouses`、`inventory`，没有单独的 V3。迁移实际是否已应用，以目标数据库 Flyway 历史为准。已创建对应的 `Product`、`Warehouse`、`Inventory` JPA 实体，尚无对应 Repository、业务接口和页面。
- JWT 已签发并验证；`roles` 已映射为 `ROLE_` 前缀的 Security 权限。用户列表和角色修改 API 限制为 Admin；角色之间没有自动继承关系。每次 JWT 认证检查数据库账号是否启用及 `authVersion`，角色实际变更会让旧 Token 在后续请求中失效。管理员创建用户及启停 API 尚未实现。
- Pinia 保存内存登录状态，刷新页面后需要重新登录。退出只清除客户端状态，尚无服务端注销或刷新 Token 接口。

PRD 描述的目标与当前实现有差异：PRD 要求管理员创建账号，但当前开发接口公开注册；服务端退出和修改密码接口仍未实现。实际角色编码为小写 `admin`、`operator`、`viewer`。管理员只能编辑其他用户的角色，不能编辑自己的角色；至少保留一个角色和一个启用管理员。

## 3. 本地运行

以下命令以仓库根目录 `Stockflow` 为起点。准备 Java 21、Docker Compose，以及符合 `frontend/package.json` 要求的 Node.js（`^22.18.0` 或 `>=24.12.0`）。

### 3.1 环境变量

根目录本地 `.env` 使用以下变量名，值由开发者自行设置：

```dotenv
POSTGRES_DB=stockflow
POSTGRES_USER=stockflow
POSTGRES_PASSWORD=replace_with_local_password
JWT_SECRET=replace_with_base64_encoded_random_key
```

用下列命令生成 JWT 密钥，再手动把结果填写到本地配置中：

```bash
openssl rand -base64 32
```

`.env` 已由 Git 忽略。不要在文档、请求示例或提交中记录真实密码、签名密钥或有效 Token。

Compose 会读取根目录 `.env` 进行变量替换，但 Spring Boot 不会因此自动获得环境变量。在 IDEA 的后端运行配置中设置上述四个变量，或在启动后端的终端加载本地 `.env`。

前端使用 `frontend/.env`：

```dotenv
VITE_API_BASE_URL=/api
BACKEND_URL=http://127.0.0.1:8080
```

前端开发代理读取通用 `.env` 中的 `BACKEND_URL`；缺失或为空时使用 `http://localhost:8080`。`VITE_` 开头的变量会暴露给浏览器，不能放秘密。开发代理不负责生产部署的路由转发。

### 3.2 启动数据库

先启动 Docker Desktop，然后在根目录执行：

```bash
docker compose up -d
docker compose ps
```

当前 Compose 只启动 PostgreSQL，不会启动前后端。

### 3.3 启动后端

可以在配置好环境变量的 IDEA 运行 `BackendApplication`。也可以在根目录终端加载自己的 `.env` 后启动：

```bash
set -a
source ./.env
set +a
cd backend
./mvnw spring-boot:run
```

默认后端地址为 `http://localhost:8080`，健康检查为 `GET /actuator/health`。启动时 Flyway 创建或检查迁移，Hibernate 校验实体映射。不会自动创建任何演示用户或管理员账号。

当前本地开发由开发者在数据库的 `user_roles` 中为指定用户关联 `roles.code='admin'`，不修改共享角色的编码来提升权限。修改关联后需要重新登录，使用包含 `admin` 的新 JWT 调用 `GET /api/users`。应用不会自动执行提权 SQL；已有 Token 不会随数据库修改自动更新。

### 3.4 启动前端

在根目录打开另一个终端：

```bash
cd frontend
npm ci
npm run dev
```

打开 Vite 打印的地址，通常为 `http://localhost:5173`。`/register` 注册开发账号，`/login` 登录。

Admin 登录成功后直接进入 `/admin`；普通账号进入 `/home`。Admin 也可通过导航栏的“用户管理”进入 Dashboard：搜索或刷新列表，选择其他用户，勾选角色，检查后确认保存。角色变更会使该用户的旧 Token 失效，需要其重新登录。当前 Dashboard 不提供创建、删除或启停账号操作。前端路由守卫和按钮仅用于界面控制，后端仍独立检查权限。

### 3.5 停止数据库

在根目录执行：

```bash
docker compose down
```

此命令保留命名数据卷。不要为了日常关闭服务添加 `-v`，它会移除 Compose 数据卷。

## 4. 验证命令

后端新增错误处理测试不依赖数据库，在 `backend` 目录执行：

```bash
./mvnw -Dtest=GlobalExceptionHandlerTest,SecurityErrorResponseTest,SecurityRoleAuthorizationTest,UserControllerSecurityTest,UserRoleUpdateTest,UserTokenValidatorTest test
```

它们检查业务异常、参数校验、错误 JSON、请求方式、未预期异常，以及角色映射。`SecurityRoleAuthorizationTest` 使用独立测试密钥和真实 HS256 Token，验证角色访问矩阵和无效 Token；两个角色检查接口仅存在于测试环境。`UserControllerSecurityTest` 测试正式用户列表 Controller、Service 和安全过滤链，Repository 使用替身，验证 Admin 可访问、其他角色不可访问、空列表及响应不包含密码哈希。这些不是实际 PostgreSQL 数据库集成测试。

角色修改测试另覆盖角色替换、重复/未知/空角色、自改拒绝、最后管理员保护、无实际变化不更新版本，以及版本变化后真实签名的旧 JWT 返回 401。锁定顺序有单元测试，但尚未通过实际 PostgreSQL 并发事务测试，不能把这些测试当作真实数据库锁行为的验证。

前端在 `frontend` 目录执行：

```bash
npm run test:unit -- --run
npm run build
```

请求函数测试使用模拟网络，不会写入开发数据库。浏览器或 `.http` 文件发送的注册请求则会实际写入数据库。

前端测试覆盖请求函数、导航入口、Admin 路由守卫、Dashboard 加载/搜索/角色确认和错误反馈。`App.spec.js` 已更新，不再断言 Vue 模板文字。后端全量测试包含 `contextLoads`，需要可用的环境变量和数据库等应用依赖。

## 5. 当前下一步

先在本地数据库验收 Admin Dashboard 的角色修改闭环，再补管理员创建/启停账号、密码修改及服务端退出，随后实现 PRD 中的商品、仓库和库存业务。用户列表当前不分页，数据量增长前应补分页。具体接口与数据库现状见对应文档。
