# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概述

知味 Agent（zhiwei-agent）：面向本地生活场景的 AI Agent 平台（Spring AI + Redis），求职简历展示项目。monorepo 结构：`backend/`（Spring Boot 3.5 / Java 21 / `com.zhiwei`）、`frontend/`（Vue3 + Vite + Vant4 移动 H5 SPA）、`admin/`（Vue3 + Element Plus 商家管理端桌面 SPA）平级；compose / PLAN / .env 在根目录。

**根目录 `PLAN.md` 是权威路线图与决策记录**（Phase 0–5 全部完成：底座 → 探店助手 → RAG → 客服+确认门 → 多 Agent 路由 → 商家管理端 → 2026-12-29 升级：安全修复 / 调用链可视化 / 订单支付与超时关单 / 30 条评测 / Flyway + CI）。做相应改动前先读 PLAN.md 对应章节，其中的变更记录取代旧决策。C 端不再有任何写店铺/写券的端点（`POST/PUT /shop`、`POST /voucher`、`POST /voucher/seckill` 已删除），商家写操作统一走 `/admin/**`（`AdminAuthInterceptor`）。

## 常用命令

环境：Windows 11 + PowerShell 5.1；Java 21 / Maven / Node / Docker。宿主 MySQL/Redis 已停用，中间件全部走 Docker。

### 中间件（仓库根目录）

```powershell
docker compose up -d        # MySQL8@3307（库 zhiwei）+ redis-stack@6380（RedisInsight http://localhost:8001）
docker exec zhiwei-redis redis-cli <命令>    # 抽查 Redis 数据
```

- 表结构与种子数据由**后端启动时 Flyway 迁移**（`db/migration/V1__init_schema.sql`，compose 不再挂载初始化脚本）；空库自动执行全部迁移，已有数据的库按 `baseline-on-migrate` 基线化为 V1 不重复建表。改表结构 = 新增下一个版本的 `V<n>__xxx.sql`（当前已到 V2，不要改已执行过的迁移）；重灌数据 = `docker compose down -v`（销毁卷，慎用）。
- `.env`（gitignored，模板 `.env.example`）只供 compose 读取；**Spring 进程不读 .env**，需要用户级环境变量 `DB_PASSWORD`（`[Environment]::SetEnvironmentVariable('DB_PASSWORD','<密码>','User')`，重开终端生效）。

### Docker 全栈部署（2026-12-23）

```bash
./scripts/deploy-docker.sh        # 构建 jar + frontend/admin dist → docker compose --profile app up -d --build
docker compose --profile app ps
```

- 默认 `docker compose up -d` 仍只起 MySQL/Redis；`profile app` 追加 `backend`(8081)、`frontend`(8080→80)、`admin`(8082→80)。
- 镜像为**宿主预构建产物 + 轻量运行时**（`eclipse-temurin:21-jre` / `nginx:alpine` / `redis/redis-stack:latest`，本机镜像源拉不到更细的 tag，能拉取后建议锁定具体版本），不在容器内跑 Maven/npm；改代码后需重跑脚本或手动 `mvn package` + `npm run build`。后端镜像带 `HEALTHCHECK`（bash `/dev/tcp` 探测 8081），frontend/admin 以 `condition: service_healthy` 等待后端。
- 后端容器 env 覆盖：`SPRING_DATASOURCE_URL`（mysql:3306）、`SPRING_DATA_REDIS_HOST=redis`、`SPRING_DATA_REDIS_PORT=6379`、`SPRING_AI_VECTORSTORE_REDIS_URI=redis://redis:6379`、`ZHIWEI_UPLOAD_IMAGE_DIR=/data/imgs/`、`LOG_LEVEL=INFO`（本地默认 debug）；`env_file: .env` 注入三个 Key。
- 共享卷 `imgs-data`：backend 写 `/data/imgs/`，frontend/admin nginx 以 `/imgs/` alias 伺服；frontend 首启把镜像内 `/seed-imgs` 复制到卷（`.seeded` 标记）。
- nginx：`/api/` → `backend:8081`（`resolver 127.0.0.11` 动态解析，后端容器重建不 502；`proxy_buffering off` + 300s 超时保证 SSE）；gzip 压缩静态资源（不含 `text/event-stream`）；`/assets/` 长缓存 immutable、`index.html` no-cache；安全头在 `security-headers.conf`（nginx `add_header` 不跨 location 继承，各 location 须 include）；客户端上传上限 50m。
- 容器日志落宿主机 `logs/`：`logs/backend/zhiwei.log`（logback 卷挂 `/app/logs`）、`logs/frontend|admin/{access,error}.log`（卷挂 `/var/log/nginx`，覆盖镜像 stdout 软链）、`logs/mysql/error.log`、`logs/redis/redis.log`（`REDIS_ARGS=--logfile`）；`docker logs` 仍可用，json-file 已加 10MB×5 轮转（`x-logging` 锚点）。

### 压测脚本

- `node scripts/bench/seckill-bench.mjs --voucher <id> --token-prefix <p> --users 1500 --total 1500 --concurrency 100`（token 需在 Redis 预置 `login:token:<prefix><n>`，每个 token 对应用户 id；跑完清理测试券/订单/Redis key 与 stream 记录）。
- `node scripts/bench/agent-latency.mjs --token <token> --runs 6`（auto 路由只读问题，采集 route/firstToken/total 延迟）。

### 后端（mvn 必须在 backend/ 下执行，或 `mvn -f backend/pom.xml`）

```powershell
mvn clean package -DskipTests
mvn spring-boot:run                  # 端口 8081；Swagger: /swagger-ui.html
mvn test                             # 集成测试，需 MySQL/Redis 容器已启动（46 个通过 + 3 个开关跳过）
mvn test "-Dtest=ZhiWeiApplicationTests#test"   # 单个测试；PowerShell 下 -D 参数必须加引号
```

### 前端（frontend/ 下）

```powershell
npm install
npm run dev      # 5173；/api 代理到 127.0.0.1:8081 并 rewrite 去前缀（替代老 nginx）
npm run build
```

前端无 lint / 类型检查（未配 ESLint/tsc）；有 Vitest 单元测试（`npm test`，jsdom + 10 个用例：markdown 清洗/formatPrice/streamChat 状态），CI 会跑 `npm test && npm run build`。管理端同构：`cd admin; npm install; npm run dev`（5174）/ `npm run build`（CI 只跑 build）。CI：`.github/workflows/ci.yml`——backend 用 MySQL/Redis 服务容器跑 `mvn verify`（Key 用占位值，`ZHIWEI_UPLOAD_IMAGE_DIR` 指向构建目录），frontend 跑 `npm ci && npm test && npm run build`，admin 跑 `npm ci && npm run build`；Node 24。真实 LLM/embedding 相关测试默认跳过，CI 不调用外部模型。

## 架构

### 后端 `backend/src/main/java/com/zhiwei/`

标准分层：controller → service（`I*Service` 接口 + impl）→ mapper（MyBatis-Plus）。薄 Controller，业务下沉 Service。统一响应 `Result{success, data, errorMsg, total}`；滚动分页用 `ScrollResult`（lastId/offset，Feed 流与关注列表）。

**鉴权链路**（`config/MvcConfig.java`）：`RefreshTokenInterceptor`（order 0，拦 `/**`，读 `authorization` 头——**无 Bearer 前缀**，刷新 `login:token:<token>` TTL）→ `LoginInterceptor`（order 1，白名单放行）→ `AdminAuthInterceptor` / `UploadAuthInterceptor`（order 2）。用户上下文存 `UserHolder`（ThreadLocal）。**ThreadLocal 生命周期是鉴权的一部分**：拦截器实现 `AsyncHandlerInterceptor`，`preHandle` 第一行先 `removeUser()` 清残留身份，`afterConcurrentHandlingStarted` 在异步请求（SSE 的 `Flux`）开始时释放——原始 servlet 线程不会执行 `afterCompletion`，否则身份会随线程回池、被下一个匿名请求继承（`InterceptorThreadLocalTest` 回归）。游客策略：**浏览公开、动作需登录**——白名单含单段 `/blog/*` 与 `/blog/likes/*`，但发布/点赞/关注/我的/聊天仍需登录。新增 `/agent/**` 接口不加白名单即天然要求登录。

**登录防护**（`utils/SlidingWindowRateLimiter`，复用 `rate_limit.lua`）：验证码校验成功后删除（一次性消费，错误尝试不消耗真实验证码）；发码每手机号 1 次/分钟（`login:code:limit:*`）；C 端登录失败 5 次/2 分钟锁定（`login:fail:*`），商家登录失败 5 次/10 分钟锁定（`login:fail:merchant:*`）。

**Redis 用法全景**（键常量集中在 `utils/RedisConstants.java`，勿散写字面量）：商户缓存 `cache:shop:`（cache-aside + 空值缓存；`CacheClient` 提供逻辑过期/互斥重建实现，**未接入主路径**，文档不要说成已启用）、GEO `shop:geo:<typeId>`、签到 Bitmap `sign:`、Feed `feed:`、点赞 ZSet `blog:liked:`、秒杀库存 `seckill:stock:<voucherId>` + 时间窗 `seckill:window:<voucherId>`（"begin:end" 毫秒，Lua 原子判断）+ 一人一单 Set `seckill:order:<voucherId>`、订单消息流 `stream.orders` + 死信流 `stream.orders.dead`、超时关单 ZSet `order:delay`（score=支付截止时间戳）、上传归属 `upload:owner:<path>`（u:<userId> / m:<shopId>，7 天）、RAG 已入库文档 id 集合 `agent:rag:doc:ids`、登录防护计数（见上）、全站/用户限流 `agent:rate:global` / `agent:rate:<userId>`、全局每日用量 `agent:usage:global:<yyyyMMdd>`、会话锁 `agent:conv:lock:<conversationId>`、RAG 锁/检索限流 `agent:rag:lock` / `agent:rag:rate:<userId>`、全局 ID `RedisIdWorker`、分布式锁 Redisson。
**键生命周期**：死信流 7 天、路由日志 7 天（且只记 `messageLength` 不存原文）、Feed 30 天、一人一单集合在活动结束 +1 天过期（`seckill.lua` 里 PEXPIREAT）；`GEO` 索引在启动时由 `GeoDataInitializer` 按 `tb_shop` 坐标幂等重建（`down -v` 后无需手工灌）；演示数据初始化见 `scripts/init-demo.ps1`（登录 + RAG 灌库，PowerShell 脚本存为 UTF-8 BOM 以避免 PS 5.1 解析中文出错）。

**秒杀异步下单链路**（`VoucherOrderServiceImpl`，资金路径改动须谨慎）：
1. `seckillVoucher(voucherId, userId)`：生成 orderId → `seckill.lua` 原子判时间窗/库存/一人一单 + 预扣 + XADD `stream.orders` → 立即返回 orderId；Lua 返回 5/6（时间窗或库存键缺失）时按 `tb_seckill_voucher` 自愈一次再重试，券不存在直接拒绝。
2. `@PostConstruct init()`：**先 `createGroupIfAbsent()` 再启动消费线程**（组不存在会 NOGROUP 死循环刷错误；BUSYGROUP 忽略，其他异常上抛阻止带病启动）。
3. 单线程消费 `g1/c1` → Redisson 锁 `lock:order:<userId>` → `self.createVoucherOrder`（`@Lazy` 自注入代理保证 `@Transactional`）：一人一单复查 + `stock > 0` CAS 扣减 + 落库（`DuplicateKeyException` 视为已购）+ 按日统计埋点 + **ZADD `order:delay` 投递支付截止** → ACK；失败的消息留在 PEL，主循环空闲时用 **XCLAIM**（空闲 ≥2s）重新认领重试，投递满 5 次复制到 `stream.orders.dead` 并 ACK（`XRANGE stream.orders.dead - +` 可查）。库存不足分支只记日志不抛异常、正常 ACK，不算毒消息。
4. **订单生命周期**：`POST /voucher-order/pay/{id}`（余额支付演示，归属 + 状态 CAS 1→2，成功后 ZREM）；`OrderTimeoutTask` 每秒（`zhiwei.order.timeout-scan-ms`）调 `cancelExpiredOrders()`：Redisson 锁 `lock:order:timeout` + ZREM 原子认领 → `cancelIfUnpaid`（状态 CAS 1→4、DB/Redis 库存 +1、SREM 一人一单集合，可重新抢购）；支付与关单靠状态条件更新互斥。超时时间 `zhiwei.order.pay-timeout-minutes`（默认 10）。
5. **一人一单的数据库兜底**（Flyway V2）：虚拟生成列 `active_flag = IF(status = 4, NULL, 1)` + 唯一索引 `(user_id, voucher_id, active_flag)`，已取消订单为 NULL 不占名额；`tb_voucher_order` 以后改表结构走 V3 起的新迁移。
6. **秒杀 Redis 键的来源**：发券（`addSeckillVoucher`，事务提交后写）；启动时 `SeckillKeyInitializer` 按数据库为未结束的券补建缺失库存键（SETNX）并刷新时间窗；管理端 `POST /admin/voucher/seckill/sync` 手动重建本店。

**上传**：`UploadController` 落盘目录外置 yaml `zhiwei.upload.image-dir`（指向 `frontend/public/imgs/` 根，`createNewFileName` 自带 `/blogs/{d1}/{d2}/` 前缀）。删除图片为 `DELETE /upload/blog?name=`，传**接口原始返回 data**（不带 `/imgs` 前缀），只允许上传者本人删除（Redis `upload:owner:<path>`，7 天），无归属记录一律拒绝。2026-12-23 加固：multipart 单文件 10MB/单请求 50MB；仅 JPG/PNG/WebP/GIF；落盘与删除路径 normalize 限定根目录，删除只接受 `/blogs/d1/d2/uuid.ext`；`/upload/**` 仍跳过 LoginInterceptor 但由 `UploadAuthInterceptor`（order 2）要求 C 端已登录或商家 token 有效（管理端 `el-upload` 须带 `authorization` 头）；前端 `utils/image.js` 上传前压到长边 ≤1600px。

resources：`seckill.lua` / `rate_limit.lua`、`mapper/VoucherMapper.xml`（namespace 已随包名改 `com.zhiwei`）、`db/migration/V1__init_schema.sql`（Flyway）、`rag/rules.md`（规则知识库，改后需 `POST /agent/rag/ingest` 重灌）。

### 管理端（Phase 5）

商家表 `tb_merchant`（phone/password salt@md5/shop_id），种子 `13900000001 / zhiwei123` 绑定 shop 1（已并入 V1 迁移）。登录态独立命名空间 `login:merchant:<token>`（Hash，TTL 720min），`AdminAuthInterceptor`（order 2）拦 `/admin/**`（除 login），上下文 `MerchantHolder`。管理端接口强制归属：店铺/券/订单只认绑定 shopId。按日订单统计 hash `admin:stats:orders:<shopId>` 在 `createVoucherOrder` 落库后埋点。`admin/` dev port 5174，token 存 sessionStorage `adminToken`。视觉与 C 端同源：`admin/src/styles/theme.css`（`--z-*` + Element Plus `--el-*` 变量；Element 组件样式异步加载，覆盖规则须带 `body` 前缀 / `:root:root` 提高优先级）；墨色侧栏 + 纸面主区，`App.vue` 包 `el-config-provider` zh-cn locale。

### 前端 `frontend/src/`

- Vant 按需引入（unplugin-vue-components + VantResolver）；**函数式组件 Toast/Dialog 样式在 main.js 手动 import**，新用其他函数式组件同理。
- **视觉系统（食帖/点菜单）**：token 与全局 Vant 变量集中在 `assets/styles/main.css`（`--z-paper/ink/red/jade/mustard`，宋体 `--z-serif`）；新页面复用 `.card`（墨线无阴影）、`.sec-title`（朱砂竖条章节标题），印章/票根母题见 `ChatWelcome.vue`、`BlogDetailView.vue`。
- `api/http.js`：axios 实例 baseURL `/api`；**每请求**从 sessionStorage 读 token 放 `authorization` 头；`success===false` → reject(errorMsg)；401 → 清 token 跳 `/login`。API 按域拆在 `api/*.js`。
- 路由 `meta.requiresAuth` 守卫（token 在 sessionStorage）；tabbar 页 `meta.tab`（`/`、`/me`、`/chat`）；未知路径重定向首页；`scrollBehavior` 恢复列表滚动位置。`/orders` 为「我的订单」（待支付倒计时、去支付、刚下单短轮询 `?expect=<orderId>`）。`/chat` 已实现多 Agent 对话（智能路由 + 场景欢迎页 + 历史会话）。
- **UGC 正文必须清洗**：食帖正文经 `utils/markdown.js` 的 `sanitizeHtml`（DOMPurify 白名单）后再 `v-html`，不要直接渲染 `blog.content`；会话 id 用 `randomId()`（`crypto.randomUUID` 在非 HTTPS 局域网/真机下不存在）。
- **SSE 必须用 fetch + ReadableStream**：axios 不支持流式响应，EventSource 带不了 authorization 头。
- **AI 对话（/chat）**：欢迎页场景卡 `ChatWelcome.vue`（预设问题走智能路由，手动专家在抽屉）；消息 Markdown 渲染用 `utils/markdown.js`（markdown-it + DOMPurify，带渲染缓存）；SSE `ui` 事件经 `UiSink`（ToolContext 可变 holder，同 `ProposalSink`）回传店铺/订单卡片 `ChatUiCards.vue`；SSE `trace` 事件为调用链（模型/路由/首字/总延迟/token/工具调用列表），气泡下可展开，历史回放同 `/messages` 的 `trace` 字段；历史会话走 `/agent/conversations` 摘要 + `/agent/conversations/{id}/messages`，会话 id 存 localStorage。**列表保活/视图细节**：`App.vue` 用 `<keep-alive :include="['IndexView','ShopListView']">` 保留首页与商户列表状态（两页用 `defineOptions` 声明组件名）；`main.js` 注册 Vant `Lazyload`，`BlogCard`/`ShopCard` 图片带 `lazy-load`；ChatWelcome/ChatView/ChatUiCards 的颜色变量统一映射到 `--z-*`；`/me/edit` 路由与 `InfoEditView.vue` 已删除（“我的”页编辑按钮只提示暂未开放，未知路径回首页）。
- **调用链（后端）**：`ChatClientConfig` 用 `TracingToolCallback.wrap(...)` 注册全部 `@Tool` 对象（`defaultToolCallbacks`），包装层把每次工具调用的名称/参数摘要/耗时/结果写入 ToolContext 里的 `TraceSink`；新增工具对象只需加入 `wrap(...)` 列表，工具方法本身无需埋点。
- **记忆条目的展示标注**：`route/ui/trace` 只挂在 `RedisChatMemoryRepository.MemoryEntry` 上，Spring AI 的 `Message` 不携带它们；每轮 `saveAll` 会用 Message 重写整个 LIST，必须先按助手消息顺序与文本合并已有条目的标注再写回（2026-12-29 修复，`AgentSessionServiceTest.annotationsOfEarlierRounds_surviveLaterSaves` 回归）。新增类似的展示字段时要同步合并，否则下一轮会把前面所有轮次的标注抹掉。
- **AI 护栏与观测（2026-12-23 起，2026-12-29 加固）**：`AgentRateLimiter` Lua 滑动窗按用户限流（`agent:rate:<userId>`，默认 10 次/60s）+ 全站限流（`agent:rate:global`，默认 300 次/60s）+ 每日 token 预算（`agent.guard.daily-token-budget`，默认 100 万，读 `agent:usage:global:<yyyyMMdd>`）；`max-tokens: 2048`；`AgentChatController` 的 auto 路由在 `boundedElastic` 上异步执行，带路由超时（`agent.guard.router-timeout-seconds` 默认 30s）与失败/超时回退探店专家、参考最近 6 条历史；SSE 流有事件间空闲超时（`stream-timeout-seconds` 默认 120s）；同会话并发用 `agent:conv:lock:<conversationId>`（SET NX + token 比对释放）串行（TTL 10 分钟 > MVC async 超时 5 分钟，正常不会提前过期）；错误事件只发通用文案，异常细节只进日志；整条对话失败/超时按消息长度估算 `failedTokens` 记入每日预算（`failedRequests` / `failedTokens`，`GET /agent/usage` 也会返回）；确认门成功且带本人 `conversationId` 时把结果写回会话记忆；RAG 管理接口（`/agent/rag/ingest`、`/search`）只允许 `agent.rag.admin-user-ids` 白名单（默认演示账号 1013,1014，可用 `RAG_ADMIN_USER_IDS` 覆盖），search 按用户限流（10 次/分钟）、topK≤20，ingest 用 `agent:rag:lock` 互斥；专家服务经 `ChatStreamSupport` 用 `.stream().chatResponse()` 捕获 usage（`stream-usage: true`）：`UsageSink` 按"usage 快照变化即新一轮"累加（探针实测当前模型同一轮多个 chunk 重复同组 usage、工具循环会换新快照；`result=null` 的尾随重复分块由 ChatStreamSupport 过滤），路由一次性调用用量另加；换模型/中转站后要重新探针确认。路由失败重试 1 次 + 本地熔断器（`router-failure-threshold` 默认 3、`router-open-seconds` 默认 60，冷却后半开放行探测，仅单实例内存状态）；`GET /agent/usage` 自查；Actuator `health,metrics` + Micrometer 指标 `zhiwei.agent.chat.requests/chat.duration/rate_limited/confirm{result}`。注意 Actuator 端点不经 MVC 拦截器，本地演示公开。
- **测试**：`mvn test` 共 49 个 @Test（46 个通过 + 3 个按开关跳过：`AgentEvalTest` / `AgentRagEvalTest` 需 `RUN_AGENT_EVAL=true`，`IngestionIncrementalTest` 需 `RUN_RAG_EMBEDDING_TEST=true`；需 MySQL/Redis 容器启动，测试自清理数据；`InterceptorThreadLocalTest` / `ToolErrorIsolationTest` / `JacksonLongIdTest` / `UsageSinkTest` / `RouterCircuitBreakerTest` 为纯单元测试不依赖容器）。`AgentEvalTest` 为 30 条用例的表驱动评测（路由 16 / 探店工具 5 / 规则 RAG 4 / 订单安全门 5），报告 `backend/target/agent-eval-report.txt` 含每条延迟与 p95；`AgentRagEvalTest` 为 10 条查询的 RAG 召回评测（topK=4 关键词命中，报告 `backend/target/agent-rag-eval-report.txt`；需先灌库）。前端 Vitest 在 `frontend` 下 `npm test`（10 用例）。
- 图片：`public/imgs` 种子图与运行期上传落盘同目录，Vite dev 直接伺服；生产由 nginx 以共享卷 `/imgs/` alias 伺服（见 Docker 全栈部署）。

### Spring AI 改造铁律（Phase 1 起，详见 PLAN.md）

1. **工具内绝不读 `UserHolder`**：`.stream()` 的工具循环跑在 Reactor 线程，ThreadLocal 不传播。Controller 在 servlet 线程取 userId，经 `.toolContext(Map.of("userId", id))` 传入；内部读 UserHolder 的 Service 方法加 userId 显式重载。
2. **LLM 不直接执行下单**：`proposeSeckill` 工具只写 Redis 待确认键（TTL 5min），`POST /agent/order/confirm` 用 GETDEL 原子取键后才调真实秒杀；订单查询必须校验归属（防提示注入 IDOR）。

**Spring AI 1.1 实测坑**：ToolContext 的 Map 不可变/被拷贝——工具向 Controller 回传数据用 **context value 里的可变 holder**（见 `ProposalSink`），不能 `map.put`；**Hutool `JSONUtil` 不识别 record**（序列化出 `{}`），record 落盘/发事件一律用 Jackson `ObjectMapper`；**中转站会截断 JSON 输出**——结构化输出别裸用 `.entity()`，取原始文本宽容解析（见 `RouterAgentService`：补截断引号/括号→正则兜底）。

新增 AI 代码全部放 `com.zhiwei.agent.*` 增量包（config/memory/tool/rag/service/controller/dto）。聊天模型走用户中转站（OpenAI 兼容，`LLM_API_KEY`/`LLM_BASE_URL`），当前 `deepseek-v4.1-flash-1017`（思考型模型，回答前有数秒思考延迟）；**base-url 已含 `/v1`，yaml 须配 `completions-path: /chat/completions`**，否则 Spring AI 默认拼出双重 /v1 → 404。embedding 走百炼 DashScope `text-embedding-v4`（`DASHSCOPE_API_KEY`；**单请求 ≤10 条，灌库按条分批**）；向量库 RedisVectorStore 复用 6380 的 redis-stack（yaml 须显式 `uri`，默认 6379），`agent.rag.store=simple` 可回退文件持久化（save 前须 mkdirs）。

## 约定与坑

- **版本矩阵锁定**（升级需对照 PLAN.md 验证）：Boot 3.5.16 / MyBatis-Plus 3.5.12（**必须带 `mybatis-plus-jsqlparser`**，3.5.9 起分页解析模块拆分，缺它启动 ClassNotFound）/ Redisson 3.52.0 / springdoc 2.8.17 / Spring AI BOM 1.1.8（仅 dependencyManagement，starter 按 Phase 引入）。
- Java 文件 Javadoc 统一 `@author xiongjie`、`@since 2026-11-30`。
- **日志**：`resources/logback-spring.xml` 控制台 + 按天滚动文件 `logs/zhiwei.log`（相对启动进程 cwd：根目录 `java -jar` → 根 `logs/`，`backend/` 下 `mvn spring-boot:run` → `backend/logs/`）；归档 `logs/zhiwei.yyyy-MM-dd.N.log.gz`（10MB 切分），保留 7 天 / 500MB；根 `logs/` 下历史 `*.out.log` 是旧手动重定向产物。
- Git：提交信息用中文 conventional 风格（`feat/fix/docs/refactor/build: 中文描述`）；**不加 Co-Authored-By 或任何 AI 署名尾注**，Contributors 只留用户本人。
- **PowerShell 5.1 写文件禁用 `Set-Content -Encoding utf8`**（带 BOM 会致 javac 失败）；批量改写用 `[System.IO.File]::WriteAllText` + `UTF8Encoding($false)`。
- **本机机器级 `JAVA_HOME` 值带字面引号**（`"D:\JDK21"`），git-bash 下 mvn 脚本 cd 失败；临时覆盖 `JAVA_HOME='D:\JDK21' mvn ...`，根治需管理员执行 `[Environment]::SetEnvironmentVariable('JAVA_HOME','D:\JDK21','Machine')`。
- 后端启动需 `LLM_API_KEY` 与 `DB_PASSWORD`（yaml 无默认值，缺失即启动失败）；两者可从根目录 `.env` 取值，但**必须 `export` 后再起 java**（`VAR=值 && java` 写法变量不进子进程环境，症状是启动正常但 DB 全部 Access denied）。
- 后端端口 8081 独占（勿与其他服务冲突）；数据隔离在 3307/zhiwei、6380。
- `.gitattributes` 为 `* text=auto`（LF 入库），不要手改工作区换行符。
- **JSON 里的 Long 一律是字符串**：`config/JacksonConfig` 把 `Long`/`long` 序列化为字符串。秒杀订单号 `timestamp << 32` 约 1.3×10^17，超过 JS 安全整数 2^53，按 JSON number 下发会被前端四舍五入（`134572702752047343` → `134572702752047340`），导致支付/查询报“订单不存在”。前端把 id 当作不透明字符串处理（不要 `Number(id)`、不要和数字 `===`）；路径参数与请求体里的字符串 id 后端仍会解析为 Long。
- **异步请求与 ThreadLocal**：任何把用户上下文放进 ThreadLocal 的新拦截器/过滤器都必须实现 `AsyncHandlerInterceptor.afterConcurrentHandlingStarted` 释放，否则 SSE 接口会让身份泄漏到线程池（2026-12-29 已修复一次真实漏洞）。
- `mvn` 启动集成测试前先停掉 `mvn spring-boot:run` 的 dev 进程：两个实例共用 `stream.orders` 消费组 `g1/c1` 会互相抢消息，测试断言不稳定。
