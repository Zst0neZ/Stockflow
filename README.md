# StockFlow

StockFlow 是一个面向小型企业的库存管理系统。已实现登录和角色分配、商品与仓库管理、当前库存与低库存查询、入库、出库、盘点调整和库存流水。AI 助手支持库存查询、库存草稿以及基于业务知识库的问答。

当前实现以下文和接口、数据库文档为准。MVP 目标与验收进度见 [PRD](docs/PRD.md#9-mvp-验收标准)。

## 1. 文档入口与维护范围

项目核心说明文档如下：

| 文档 | 当前是否必要 | 记录内容 |
|---|---|---|
| [README.md](README.md) | 必要 | 项目状态、运行方法、文档入口和验证命令 |
| [docs/PRD.md](docs/PRD.md) | 保留 | 产品目标、业务范围和验收进度 |
| [docs/API.md](docs/API.md) | 必要 | 当前接口、请求字段、认证、响应和错误规则 |
| [docs/DATABASE.md](docs/DATABASE.md) | 必要 | 当前表结构、关系、约束、角色初始化和迁移规则 |
| [docs/AI_BOUNDARIES.md](docs/AI_BOUNDARIES.md) | 必要 | AI 可用工具、库存草稿的确认与执行边界 |

业务知识助手的知识源见 [docs/knowledge/README.md](docs/knowledge/README.md)：包含库存术语、操作规则、盘点、补货、质量追溯、权限及常见问答，并区分当前实现与通用建议；另附官方资料来源和 30 道验收题。后端已接入 Ollama + pgvector 检索，首次使用需导入文档，配置见下文。

现阶段不必另外建立独立的前端设计文档、权限设计文档、错误码字典、测试报告、部署手册或复杂架构文档。相关少量内容分别写在上述文档中，避免重复。出现复杂部署、独立模块或重要架构取舍时再拆分。

暂不手工维护第二份 OpenAPI 文档；当前没有配置 Swagger/OpenAPI 页面。以后接入自动生成的接口文档时，应统一维护入口，避免与 `API.md` 的字段说明重复。

`frontend/README.md` 目前是 Vue 模板说明；运行项目优先参考本文件，不必再维护一份相同的项目级说明。

修改规则：接口变化同步更新 `API.md`；新增数据库迁移同步更新 `DATABASE.md`；产品目标变化更新 PRD；启动方式变化更新 README。不要把 SQL 全文复制进文档，迁移脚本是数据库结构的依据。

## 2. 当前技术栈和实现边界

- 后端：Java 21、Spring Boot 4.1.2、Spring MVC、Spring Security、Spring Data JPA、Validation、Flyway。
- 数据：业务库使用 PostgreSQL 17，AI 调用限额使用 Redis。可另启独立 pgvector 库和本地 Ollama 支持知识检索。
- 前端：Vue 3、JavaScript、Vite、Vue Router、Pinia、Bootstrap 和浏览器 `fetch`。
- 业务库有七张核心表。Flyway V1 建立用户和角色，V2 建立商品、仓库和当前库存，V3 建立库存流水。各环境的应用版本以自己的 Flyway 历史为准。
- JWT 认证检查账号启用状态和 `authVersion`，角色实际变更会使旧 Token 在后续请求中失效。用户列表和角色分配需要 `admin`，库存和基础资料写操作需要 `operator`。多角色权限取并集。
- Pinia 保存内存登录状态，刷新页面后需要重新登录。退出只清除客户端状态，尚无服务端注销或刷新 Token 接口。

当前开发接口公开注册并分配 `viewer`。管理员可调整其他用户角色，系统保护最后一个启用管理员。受控建号、账号资料修改及启停、修改密码和服务端退出仍是 MVP 待办。首页提供账户信息和模块入口，工作台统计待接入。

## 3. 本地运行

### AI 连续问答（2026-11-18）

后端已接入 Spring AI 2.0.2 和 DeepSeek Starter，提供 `POST /api/ai/chat`。
当前支持连续问答、按完整 SKU 或商品关键词与仓库名称查询真实库存，以及生成入库、出库和盘点草稿。
AI 聊天不执行写操作；用户在页面预览并点击确认后，复用现有库存批量接口执行。
前端登录后点击导航栏或首页的 **AI Chat**，进入 `/ai` 页面测试。
支持示例问题、发送等待、错误提示和新建对话。后端根据登录用户和会话编号隔离上下文，
保留最近最多5轮成功问答、总计不超过12000字符，历史回答最多保留4000字符，闲置30分钟后过期。
全局最多256段内存会话，失败问答不入历史，同一会话同时只能处理一个请求。
记录只在后端内存中，重启清空；页面刷新或离开后不恢复会话编号，旧记录会在过期清理时移除。
“新建对话”删除当前用户的旧会话并清空界面；切换账号时清空本页并忽略旧账号未完成的回答。
库存追问需重新查询，工具只接受当前保留的用户消息中出现的SKU，不能使用模型自己编造的SKU。
库存查询结果另以数据库表格展示，方便核对；工具结果明细不会存入跨轮历史。

后端启动时默认启用 AI，无需设置 Active profiles 或 `SPRING_PROFILES_ACTIVE=ai`。
启动前必须在 IDEA 的 `BackendApplication` 运行配置或启动终端中设置 `DEEPSEEK_API_KEY`；
原有配置中的 `SPRING_PROFILES_ACTIVE=ai` 可以移除。
不要把真实密钥写入配置文件；根目录 `.env` 不会被 Spring Boot 自动加载。

AI 配置已统一放在 `backend/src/main/resources/application.yaml`，显式选择 `deepseek-flash`，关闭思考模式、限制输出为 1024 token，
最多尝试 2 次。模型属性使用 `spring.ai.deepseek.chat.model`，不是 `chat.options.model`。
请求需要登录 Token，示例见 `backend/ai.http`；发起真实聊天会产生 API 用量费用。
模型服务不可用时返回 502，Redis 次数校验不可用时返回 503，错误格式仍为 `{"message":"..."}`。

无数据库、无真实 API 调用的 AI 测试：在 `backend` 目录运行
`./mvnw -Dtest=AiConversationStoreTest,AiServiceTest,AiControllerTest,AiConfigurationTest,InventorySkuLookupTest,InventoryDraftServiceTest,InventorySearchTest test`。

验收：先在商品管理中复制一个启用商品的完整 SKU（区分大小写），在 AI Chat 中发送
“查询 SKU <实际SKU> 的库存，请按仓库列出”。应看到 AI 回答及数据库查询表格，
与库存页面核对；再用不存在的 SKU 验证未找到提示。未发生库存流水的启用商品/仓库组合按 0 展示。
接着追问“哪些仓库低库存？”，应重新查询相同SKU。点击“新建对话”后再问同样的问题，
应要求提供SKU；过期会话返回404，需点击“新建对话”重新开始。
每页最多 20 个启用仓库，单次问答最多 4 次工具调用，不计算未完整取回数据的全仓总量。
本地隔离测试使用模型与数据库替身，不代表真实模型和 PostgreSQL 已完成端到端验收。

### 业务知识库 RAG（2026-11-19）

聊天继续使用 DeepSeek；Embedding 使用本机 Ollama 的 `bge-m3`，输出 1024 维。先启动 Ollama，执行 `ollama pull bge-m3`，再从仓库根目录启动独立向量数据库：

```bash
docker compose --profile knowledge up -d knowledge-postgres
```

知识库默认连接 `localhost:5433/stockflow_knowledge`，独立数据卷，不修改业务库。默认复用 `POSTGRES_USER` 和 `POSTGRES_PASSWORD` 的值；如设置独立凭据，Compose 和后端均需设置 `RAG_DB_USER`、`RAG_DB_PASSWORD`。这些凭据在新数据库首次初始化时生效，已有卷不会随环境变量自动改密码。

后端依旧要在 IDEA 或启动终端配置环境变量，根目录 `.env` 不会自动加载。可覆盖 `OLLAMA_BASE_URL`（默认 `http://localhost:11434`）、`RAG_DB_URL`；设置 `AI_KNOWLEDGE_ENABLED=false` 可停用知识检索。不要把密钥、密码放进前端配置。使用其他 Embedding 模型前需核对维度并制定索引迁移方案；当前迁移固定为 1024 维。

Maven 构建会将 `docs/knowledge/*.md` 打包进后端 classpath。首次启动后，管理员调用 `POST /api/knowledge/reindex` 导入；此接口只读固定打包文档，不接收用户任意文件路径。按规则小节切分，仅导入 `rag_ingest: true` 的 8 份业务文件（当前 66 条），排除目录、验收题和来源记录。导入会调用本地 Ollama；同版本重复导入返回 `UNCHANGED`，不会重复追加。`?force=true` 可强制重建。内容修改后先重新构建/启动，再导入；删除或重命名文档时先在 `backend` 执行 `./mvnw clean package -DskipTests`，避免旧资源残留在构建目录。

知识表由独立 Flyway 在首次知识库访问时迁移，路径 `db/knowledge`，与业务库 `db/migration` 分开。索引重建在知识库事务中完成；失败保留原索引，但新文档版本与旧索引不匹配时暂停使用旧规则。普通业务和纯库存查询不依赖知识库在启动时可用。

管理员可用 `POST /api/knowledge/search`、正文 `{"query":"账面100，实盘97，盘点填多少？"}` 单独检查召回。普通登录用户通过原 AI Chat 使用 `searchBusinessKnowledge` 工具；业务规则回答要求本轮检索，返回文本追加实际检索来源。每次最多返回 4 个片段，相似度阈值 0.45 是初始配置，需用题集校准。没有命中或服务不可用时明确提示依据不足。是否发起工具调用和回答措辞仍需真实聊天验收。

离线回归（不调用 Ollama/DeepSeek，不连接业务数据库）：

```bash
cd backend
./mvnw -Dtest=KnowledgeDocumentLoaderTest,KnowledgeServiceTest,AiServiceTest,AiConfigurationTest,AiControllerTest,SecurityRoleAuthorizationTest test
```

可选真实本地集成测试：设置 `RAG_INTEGRATION=true`、`RAG_TEST_USER`、`RAG_TEST_PASSWORD` 后运行 `./mvnw -Dtest=KnowledgeIntegrationTest test`。此测试会向 `localhost:5433/stockflow_knowledge` 导入或更新索引，仅调用本地 Ollama，不调用付费聊天模型；不要将该端口指向业务库。

### Redis 用户 AI 调用限额（2026-11-19）

`docker compose up -d` 同时启动 PostgreSQL 和 Redis；只启动 Redis 可运行 `docker compose up -d redis`。
Redis 本地端口仅绑定 `127.0.0.1:6379`，使用独立数据卷与 AOF（每秒刷盘），正常重启保留计数。
不要用 `down -v` 清除数据卷；异常断电仍可能丢失最后约一秒尚未刷盘的更新，限额不是计费账本。

默认每个登录用户每 60 秒最多 10 次、每 24 小时最多 100 次 AI 聊天尝试。
两个固定窗口分别从首次获准请求开始，自动过期，不按自然分钟或零点重置；窗口边界可能出现短时间突发。
通过参数验证且 AI 已启用后，在分配对话和调用模型前扣次数；无效/忙碌会话或模型失败仍计数，不退款，手动重试另计。
未登录、参数校验失败、AI 未启用不扣；超限请求不增加任何窗口计数，也不延长窗口。
同一聊天中的工具往返和供应商重试不另计，因此该限额不是模型 API 次数、token 或费用上限。

超限返回 `429`、中文 `message` 和秒数 `Retry-After`，前端沿用现有错误提示。
Redis 不可用时 AI 返回 `503`，不调用模型；其他业务接口不依赖该限流检查，整体健康接口会反映 Redis 状态。
用户标识只取已验证 JWT 的 subject；多个后端连接相同 Redis 即共享计数，Lua 保证同时校验与更新的原子性。

后端环境变量（IDEA 运行配置或启动进程环境，根 `.env` 不会由 Spring Boot 自动加载）：

| 变量 | 默认值 | 用途 |
|---|---|---|
| `REDIS_HOST` | `localhost` | Redis 地址 |
| `REDIS_PORT` | `6379` | Redis 端口 |
| `REDIS_PASSWORD` | 空 | Redis 密码，生产须在服务端和客户端同时配置认证 |
| `AI_RATE_LIMIT_MINUTE_LIMIT` | `10` | 每 60 秒次数，必须大于 0 |
| `AI_RATE_LIMIT_DAILY_LIMIT` | `100` | 每 24 小时次数，必须大于 0 |
| `AI_RATE_LIMIT_ENABLED` | `true` | 服务端显式关闭限流，仅用于受控开发或测试 |

本次 Redis 只保存限流计数，AI 对话和前端草稿没有迁移至 Redis；多 Pod 的对话共享仍需单独实现。
本地 Redis 无密码且只开放回环端口；部署时使用私有网络、认证及独立环境的数据空间，不能直接照搬公开到公网。

无 Redis 单元验证：`cd backend` 后运行
`./mvnw -Dtest=AiRateLimiterTest,AiServiceTest,AiControllerTest,AiConfigurationTest,GlobalExceptionHandlerTest test`。
真实 Redis 验证（不调用模型、不操作业务库）：
`STOCKFLOW_TEST_REDIS=true ./mvnw -Dtest=AiRateLimiterRedisIntegrationTest test`。
后者默认连接本机 6379，使用唯一负数测试用户的临时键并只清理自己的键，不能连接生产 Redis。

### AI 商品关键词查询与近似候选（2026-11-19）

可以直接问“墨尔本中心仓库，都有什么27寸显示器”，无需先提供 SKU。
后端匹配仓库名称或编码，按商品名称、SKU 片段查询，常见空格及“27寸 / 27 英寸”归一处理。
最多 3 个商品关键词，全部匹配；未命中时，后端按相邻字符片段的匹配数量排序返回近似候选，
页面标明“近似结果，请核对规格”，不把其他尺寸或型号当成精确结果。近似搜索不保证理解所有同义词或错别字。
仓库有多项匹配时先列候选；仓库未找到或停用时不扩大为全部仓库。支持低库存和“下一页”追问，
每页最多 20 条。数据库表格与模型文本独立展示，库存为 0 与没有匹配结果分别提示。
近似候选必须由用户选定后才能生成操作草稿，预览和确认流程不变。

### AI 库存操作草稿（2026-11-19）

在 AI Chat 输入“给 MEL-01 仓库的 LAPTOP-001 入库 20 台，原因：采购到货”，
也可直接说“给墨尔本中心仓库入库DEMO-KEYBOARD20个原因是采购到货”。示例仅用于说明，实际记录须已存在。
AI 理解商品、仓库名称或编码、连写数量，也可结合上下文理解“还是刚才的仓库”等补充，不要求固定格式或重复编码。
后端将名称或编码匹配为真实记录，多个匹配时请用户选择，唯一匹配则在草稿中展示真实名称和编码供人工核对。
只有无法确定的信息才需补充；名称匹配支持包含关系，编码先精确匹配，再尝试忽略大小写匹配。盘点示例：“将 MEL-01 仓库的 LAPTOP-001 盘点为 15 台”。
一次最多识别 20 条，待确认列表可组合多轮草稿，最多 100 条。

草稿展示数据库核对后的商品和仓库，可编辑类型、数量、原因、备注或删除操作。
有未解决项时，该轮全部建议不加入待确认列表，可结合上下文补充缺失信息。
调整之前的建议会生成新草稿，需删除不再适用的旧草稿。点击“检查并预览”查看当前和预计库存，修改草稿后需重新预览。只有拥有 `operator` 角色的账号可在页面确认执行。确认后会更新业务库存和流水，验收请使用专用测试库和测试账号。

盘点预览后如果相关库存版本发生变化，确认会拒绝整个批次。检查期间收发和实盘结果，重新预览后再确认。网络故障等导致执行结果未知时，保留原批次和原请求编号直接重试，或核对流水后放弃本地草稿。刷新、离开页面、新建对话或切换账号会清空本地草稿。结果未知时先查流水，再考虑重新建草稿。
商品/仓库新增、编辑、停用以及历史流水修改删除均未接入 AI。

以下命令以仓库根目录 `Stockflow` 为起点。准备 Java 21、Docker Compose，以及符合 `frontend/package.json` 要求的 Node.js（`^22.18.0` 或 `>=24.12.0`）。

### 3.1 环境变量

根目录本地 `.env` 使用以下变量名，值由开发者自行设置：

```dotenv
POSTGRES_DB=stockflow
POSTGRES_USER=stockflow
POSTGRES_PASSWORD=replace_with_local_password
JWT_SECRET=replace_with_base64_encoded_random_key
DEEPSEEK_API_KEY=replace_with_your_deepseek_api_key
```

用下列命令生成 JWT 密钥，再手动把结果填写到本地配置中：

```bash
openssl rand -base64 32
```

`.env` 已由 Git 忽略。不要在文档、请求示例或提交中记录真实密码、签名密钥或有效 Token。

Compose 会读取根目录 `.env` 进行变量替换，但 Spring Boot 不会因此自动获得环境变量。在 IDEA 的后端运行配置中设置上述变量，或在启动后端的终端加载本地 `.env`。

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

当前 Compose 启动 PostgreSQL 和 Redis，不会启动前后端。

仓库内的 [演示数据脚本](docs/stockflow_demo_data.sql) 适用于已完成 V1～V3 迁移的专用演示库。脚本会覆盖已有演示库存余额，流水按请求编号去重。请在空的演示库中一次性导入，有启用的演示操作员时可同时导入示例流水。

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

前端测试覆盖请求函数、导航与角色守卫、用户管理、AI 对话及库存草稿。后端全量测试包含应用上下文和会插入、清理测试数据的库存集成测试。运行 `./mvnw test` 前应显式指向专用 PostgreSQL 测试数据库，并配置应用所需环境变量。库存并发、重复请求和批量回滚由真实 PostgreSQL 测试覆盖，使用替身的测试仅验证应用逻辑。Redis 与知识库的可选集成测试见前文。

## 5. 当前下一步

1. 用专用数据库持续验证三种角色的库存流程、盘点并发、停用与入库竞争、幂等和回滚，接入 CI 并补齐前后端容器启动。
2. 完成账号生命周期，包括受控初始化管理员、管理员创建和启停账号、密码修改、服务端退出及用户分页。
3. 完成工作台和库存查询易用性，包括低库存计数、最近操作、可搜索的商品与仓库选择器、操作人筛选。
4. 使用 [知识问答题集](docs/knowledge/09-问答验收题集.md) 验收真实聊天模型、工具调用和引用，评估流水统计和补货建议的后续范围。
