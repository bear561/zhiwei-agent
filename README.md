# 知味 Agent（zhiwei-agent）

> **基于 Spring AI + Redis 的多 Agent 本地生活平台** —— 在高并发点评业务底座上叠加 AI Agent 层的求职展示项目。
> "知味" = 懂美食 + RAG 知识库双关。

- **业务底座**：短信登录、商户缓存、GEO 附近商户、Lua + Stream 异步秒杀、Feed 流、签到 Bitmap、探店笔记与关注
- **AI 四阶段**：智能探店助手（Tool Calling + SSE）→ RAG 点评知识库（RedisVectorStore）→ 智能客服 + 安全秒杀确认门 → 多 Agent 路由协作
- **对话体验**：场景化欢迎页（智能路由 + 专家抽屉）、历史会话恢复、Markdown 流式渲染、店铺/订单结构化卡片（随聊天记忆持久化）
- **订单闭环**：秒杀下单 → 异步落库 → 余额支付 / 10 分钟未支付自动关单（ZSET 延迟队列，库存回补）
- **工程化**：LLM 限流与 token 用量账本、Agent 调用链可视化、Actuator/Micrometer 指标、24 个自动化测试 + 30 条用例的 AgentEval 黄金评测、Flyway 迁移、GitHub Actions CI、Docker 全栈部署
- **双端 SPA**：C 端 Vue3 + Vite + Vant4 移动 H5（食帖/点菜单视觉）、管理端 Vue3 + Element Plus 桌面 SPA（同源视觉）

## 技术栈

| 层 | 选型 |
|---|---|
| 后端 | Spring Boot 3.5.16 · Java 21 · Spring AI 1.1.8 · MyBatis-Plus 3.5.12 · Redisson 3.52.0 · springdoc 2.8.17 · Actuator/Micrometer |
| 前端 | C 端：Vue 3.5 · Vite 7 · Vant 4 · Pinia 3 · markdown-it · DOMPurify；管理端：Vue 3 + Element Plus |
| 中间件 | MySQL 8（Docker@3307）· redis-stack（Docker@6380，业务 + RediSearch 向量检索共用）· RedisInsight@8001 |
| 模型 | 聊天：OpenAI 兼容接口（DeepSeek 系，base-url 可换）· Embedding：阿里 DashScope `text-embedding-v4` |
| 部署 | 多容器 compose（backend / frontend nginx / admin nginx）+ 共享图片卷；Logback 按天滚动日志 |

## 架构

```mermaid
flowchart TB
    SPA[移动 H5 SPA<br/>Vue3 + Vant4] -->|/api 代理 · SSE| Chat[AgentChatController<br/>route/message/ui/confirm/trace/done/error]
    Chat -->|限流 Lua 滑动窗| Rate[(agent:rate:*)]
    Chat -->|用量入账| Usage[(agent:usage:*)]
    Chat -->|TracingToolCallback| Trace[调用链：工具/耗时/token<br/>SSE trace 事件 + 随记忆持久化]
    Chat -->|Micrometer| Metrics[Actuator / Micrometer]
    Chat -->|mode=auto 默认| Router[RouterAgent<br/>轻量·结构化输出 RouteDecision]
    Router --> Dispatcher[AgentDispatcher<br/>路由日志 agent:route:log]
    Chat -->|手动 mode 直连| Dispatcher
    Dispatcher --> EX[探店专家<br/>Shop/Blog/Voucher/Sign 工具]
    Dispatcher --> SV[客服专家<br/>规则知识库 + Sign/Voucher 工具]
    Dispatcher --> OD[订单专家<br/>Order/Voucher/Shop 工具]
    EX & SV & OD -->|共享 conversationId| Mem[(Redis 聊天记忆<br/>agent:chat:mem:*)]
    EX & SV & OD --> Tools[业务工具层<br/>userId 经 ToolContext 注入]
    Tools --> Biz[(MySQL + Redis 业务层<br/>缓存/GEO/Stream/Bitmap)]
    EX & SV -->|QuestionAnswerAdvisor| VS[(RedisVectorStore<br/>hmdp-index · HNSW)]
    Ingest[IngestionService<br/>shop/blog/rules.md 幂等灌库] --> VS
    Ingest -->|embedding| Dash[DashScope text-embedding-v4]
    OD -->|proposeSeckill 只提议| Confirm[(agent:confirm:*<br/>TTL 5min)]
    Confirm -->|POST /agent/order/confirm<br/>GETDEL 原子取键| Seckill[秒杀链路<br/>Lua 预扣 + Stream 异步落库]
    Seckill --> Biz
    Seckill -->|落库后 ZADD 支付截止| Delay[(order:delay<br/>ZSET 延迟队列)]
    Delay -->|每秒扫描 · Redisson 锁 + ZREM 认领| Timeout[超时关单<br/>取消订单 + 回补 DB/Redis 库存]
    Pay[POST /voucher-order/pay<br/>状态 CAS 1→2] --> Seckill
```

**两条安全铁律**（贯穿 AI 层）：

1. **工具内绝不读 ThreadLocal**：流式工具循环跑在 Reactor 线程，`UserHolder` 不传播；Controller 在 servlet 线程取 userId 经 `toolContext` 注入，用户级 Service 方法加显式 userId 重载。
2. **LLM 不直接碰钱**：`proposeSeckill` 只写待确认提议键（TTL 5min），独立 REST 确认接口 `GETDEL` 原子取键后才调真实秒杀；订单查询校验归属，防提示注入 IDOR。
3. **用户上下文的生命周期**：登录拦截器实现 `AsyncHandlerInterceptor`，SSE 等异步请求开始即释放 ThreadLocal，`preHandle` 先清掉线程残留身份——否则身份会随 Tomcat 线程回到线程池，被下一个匿名请求继承（鉴权绕过）。
4. **登录与上传的最小防护**：验证码一次性消费、发码与登录失败滑动窗口限流、图片删除只允许上传者本人、食帖正文 DOMPurify 白名单渲染。

## Redis 用法全景

| 键 | 结构 | 用途 |
|---|---|---|
| `cache:shop:*` / `cache:shopTypeList` | String | 商户缓存：cache-aside + 空值缓存防穿透（逻辑过期/互斥重建实现见 `CacheClient`，未接入主路径） |
| `lock:order:*` / `lock:order:timeout` | Redisson | 一人一单分布式锁 / 超时关单扫描互斥 |
| `shop:geo:<typeId>` | GEO | 附近 5km 商户按距离排序 |
| `seckill:stock:<voucherId>` | String | 秒杀库存 Lua 原子预扣 |
| `seckill:order:<voucherId>` | Set | 一人一单集合（Lua SISMEMBER/SADD），超时关单时 SREM 允许重新抢购 |
| `seckill:window:<voucherId>` | String | 秒杀活动时间窗 "begin:end"（毫秒），Lua 预扣前原子判断；发券写入、启动/请求时按数据库自愈 |
| `stream.orders` | Stream | 秒杀异步下单：消费组 g1 + XCLAIM 重试（空闲 ≥2s）+ 投递超限转死信 `stream.orders.dead` + 启动自动建组 |
| `order:delay` | ZSet | 超时关单延迟队列：score = 支付截止时间戳，定时扫描 ZREM 认领后取消并回补库存 |
| `upload:owner:<path>` | String | 上传归属（u:<userId> / m:<shopId>，7 天），图片删除只允许上传者本人 |
| `order:delay` | ZSet | 超时关单延迟队列：score = 支付截止时间戳，定时扫描 ZREM 认领后取消并回补库存 |
| `sign:<userId>:<yyyyMM>` | Bitmap | 签到：BITFIELD 统计连续签到 |
| `feed:<userId>` | ZSet | 关注 Feed 收件箱：score 时间戳滚动分页 |
| `blog:liked:<blogId>` | ZSet | 点赞榜：score 点赞时间 |
| `icr:<biz>:<date>` | String | 全局唯一 ID：自增序列 + 时间戳拼接 |
| `login:code:*` / `login:token:*` / `login:merchant:*` | String / Hash | 验证码（2min）/ C 端登录态 / 商家管理端登录态 |
| `agent:chat:mem:<userId>:<cid>` | LIST | 聊天记忆：pipeline DEL+RPUSH+EXPIRE，窗口 40 条 / TTL 7 天；条目可带 route/ui/trace 展示数据 |
| `hmdp:doc:*` + `hmdp-index` | JSON + RediSearch | RAG 向量库：HNSW + metadata 过滤（docType/area/shopId/typeId） |
| `agent:confirm:<userId>:<voucherId>` | String | 秒杀待确认提议：TTL 5min，GETDEL 确认门 |
| `agent:route:log` | LIST | 路由决策可观测性：LPUSH + LTRIM 保留 200 条，7 天 TTL，只记消息长度不存原文 |
| `agent:rate:<userId>` / `agent:rate:global` | ZSet + Lua | 每用户 / 全站 LLM 调用滑动窗口限流（默认 10 次/60s、全站 300 次/60s，`agent.guard.*` 可配） |
| `agent:usage:<userId>` / `agent:usage:global:<yyyyMMdd>` | Hash | 每用户 token 账本 / 全站每日账本（每日 token 预算默认 100 万） |
| `agent:conv:lock:<conversationId>` | String | 会话级生成锁（SET NX + token 释放），同一会话同时只允许一条 SSE 在生成 |
| `agent:rag:lock` / `agent:rag:rate:<userId>` | String / ZSet | RAG 灌库互斥锁（10min）/ 检索测试按用户限流（10 次/分钟） |
| `agent:rag:stats` | Hash | 灌库统计 |
| `agent:rag:doc:ids` | Set | 已入库文档 id 集合：重灌时据此清理源数据已删除的旧文档（增量同步） |
| `login:code:limit:*` / `login:fail:*` / `login:fail:merchant:*` | ZSet + Lua | 登录防护：发码 1 次/分钟、C 端登录失败 5 次/2 分钟锁定、商家登录失败 5 次/10 分钟锁定 |

## AI 层设计亮点

- **SSE 流式对话**：Spring MVC + Reactor `Flux`，事件契约 `route / message / ui / confirm / trace / done / error`；前端 fetch + ReadableStream（axios 不支持流、EventSource 带不了鉴权头）；JSON 卡片事件经 `UiSink`（ToolContext 共享 holder）回传，随助手记忆持久化，离开页面/刷新可还原
- **调用链可视化**：`TracingToolCallback` 包装全部 `@Tool` 工具，记录每次工具调用的名称/参数摘要/耗时/结果状态，流结束汇总模型、路由/首字/总延迟与 token 用量，以 `trace` 事件下发并随记忆持久化，前端助手气泡可展开查看
- **多 Agent 路由**：轻量 Router（无工具无记忆）few-shot 结构化输出；截断 JSON 宽容解析 + 正则兜底；三专家共享记忆，跨 Agent 指代（"就刚才那家，帮我抢券"）可衔接。路由在 `boundedElastic` 上异步执行（不占 servlet 线程），带 30s 超时回退探店专家，并把最近 6 条对话作为指代上下文
- **RAG 管线**：Shop→自然语言模板、Blog→TokenTextSplitter 切块、rules.md→规则文档；确定性 id 幂等重灌，并增量清理源数据已删除/切块变化的旧文档；客服专家仅检索 `docType == 'rule'`；知识库与工具实时数据冲突时以工具为准
- **human-in-the-loop 资金门**：提议/确认分离 + GETDEL 原子消费 + 过期/重复拒绝 + Lua 一人一单二道防线，数据库以虚拟生成列唯一索引 `(user_id, voucher_id, active_flag)` 兜底一人一单（已取消订单不占名额）
- **消息可靠投递**：订单消息 Stream 消费失败后 XCLAIM 重新认领重试，投递满 5 次转入死信流并 ACK，毒消息不再阻塞消费组；秒杀 Redis 键缺失时按数据库自愈
- **LLM 护栏与成本**：Lua 滑动窗口按用户与全站限流，超限返回友好 SSE error；每日 token 预算（`agent.guard.daily-token-budget`）与 `max-tokens: 2048` 限制成本；会话级 Redis 锁防止同会话并发写乱记忆；SSE 流有事件间空闲超时，错误只回通用文案（异常细节只进日志）；工具异常只向模型回传通用文案；路由失败重试 1 次 + 连续失败熔断（冷却后回退探店专家）；整条对话失败/超时按消息长度估算 `failedTokens` 计入每日预算；流式 usage 按模型轮次快照累加（工具循环每轮都计入），路由调用用量另加；专家服务用 `.stream().chatResponse()` 捕获流式 usage（`stream-usage: true`），按用户累计 token；`GET /agent/usage` 可查本人用量
- **可观测性**：`/actuator/health`、`/actuator/metrics`；自定义指标 `zhiwei.agent.chat.requests`、`zhiwei.agent.chat.duration`、`zhiwei.agent.rate_limited`、`zhiwei.agent.confirm{result}`；Logback 按天滚动 `logs/zhiwei.log`
- **订单生命周期**：异步落库后投递 `order:delay` 延迟队列；定时任务按截止时间扫描，Redisson 锁 + ZREM 原子认领保证多实例不重复处理；取消时回补 DB/Redis 库存并解除一人一单限制；支付走状态 CAS 更新，与关单互斥
- **模型解耦**：OpenAI 兼容接口，`LLM_BASE_URL` 一键换 DeepSeek 官方 / Kimi / 智谱等；embedding 独立配置
- **前端体验细节**：`keep-alive` 保留首页/商户列表状态（从详情返回不重新加载）；Vant Lazyload 图片懒加载；Chat 组件颜色变量统一映射 `--z-*`；删除未实现的 `/me/edit` 路由与页面；管理端关闭 Element 按需样式注入（避免 CSS 双份）并补全危险色/成功/警告浅色变量

## 模型配置

| 用途 | 默认 | 环境变量 | 说明 |
|---|---|---|---|
| 聊天 | OpenAI 兼容中转站 `deepseek-v4.1-flash-1017` | `LLM_API_KEY` / `LLM_BASE_URL` | base-url 含 `/v1` 时须配 `completions-path` 避免双重 /v1 |
| Embedding | DashScope `text-embedding-v4` | `DASHSCOPE_API_KEY` | 单请求 ≤10 条，灌库按条分批；**一个索引绑定一个 embedding 模型**，换模型 = 换 index-name + 全量重灌 |

## 快速开始

### 本地开发

环境：JDK 21 · Maven · Node · Docker（Windows/Linux/macOS 均可，仓库脚本以 Windows PowerShell 为例）。

```powershell
# 1. 中间件（MySQL8@3307 空库 zhiwei + redis-stack@6380；表结构与种子数据由后端启动时 Flyway 自动迁移）
copy .env.example .env   # 填 DB_PASSWORD（新密码）
docker compose up -d

# 2. 后端进程环境变量（Spring 不读 .env）
[Environment]::SetEnvironmentVariable('DB_PASSWORD','<同 .env>','User')
[Environment]::SetEnvironmentVariable('LLM_API_KEY','<聊天 Key>','User')
[Environment]::SetEnvironmentVariable('DASHSCOPE_API_KEY','<百炼 Key>','User')
# 重开终端后：
mvn -f backend/pom.xml clean package -DskipTests
java -jar backend/target/zhiwei-agent-0.0.1-SNAPSHOT.jar   # 8081

# 3. 前端（C 端移动 H5 + 商家管理端桌面 SPA）
cd frontend; npm install; npm run dev    # 5173，/api 代理 8081
cd ../admin; npm install; npm run dev    # 5174，商家登录 13900000001 / zhiwei123

# 4. 演示数据：GEO 与秒杀 Redis 键由后端启动时自动同步；RAG 灌库（rules.md 变更后需重灌）
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/init-demo.ps1
#    默认演示账号 13800000001（白名单 agent.rag.admin-user-ids 默认 1013,1014，可用 RAG_ADMIN_USER_IDS 覆盖）
# 5. 浏览器 http://localhost:5173 登录玩起
```

### Docker 全栈部署

根目录 `.env` 需包含 `DB_PASSWORD`、`LLM_API_KEY`、`DASHSCOPE_API_KEY`；`docker compose up -d` 仍只启动中间件，`--profile app` 才追加 `backend / frontend / admin` 三个容器。

```bash
# Git Bash / WSL / Linux / macOS：一键构建产物并启动全栈
./scripts/deploy-docker.sh
```

```powershell
# Windows PowerShell 等价步骤
mvn -f backend/pom.xml clean package -DskipTests
cd frontend; npm ci; npm run build; cd ..
cd admin; npm ci; npm run build; cd ..
docker compose --profile app up -d --build
```

镜像说明：后端镜像只含 JRE + 预构建 jar，前端/管理端镜像只含 nginx + 预构建 dist（构建快、体积小）；`frontend/nginx.conf` 负责 SPA 回退、`/api` 反代（关闭缓冲支持 SSE）与 `/imgs` 静态服务；`backend / frontend / admin` 共享 `imgs-data` 卷（种子图 + 运行期上传）。容器内通过环境变量覆盖数据库/Redis/向量库地址与上传目录（`SPRING_DATASOURCE_URL`、`SPRING_DATA_REDIS_HOST`、`SPRING_AI_VECTORSTORE_REDIS_URI`、`ZHIWEI_UPLOAD_IMAGE_DIR=/data/imgs/`）。

| 端口 | 本地开发 | Docker 全栈（profile `app`） |
|---|---|---|
| 8081 | 后端 API（Swagger：`/swagger-ui.html`） | 后端 API |
| 5173 / 5174 | C 端 / 管理端 dev server | — |
| 8080 / 8082 | — | C 端 H5（nginx）/ 管理端（nginx） |
| 3307 / 6380 / 8001 | MySQL / Redis / RedisInsight | 同左 |

登录为短信验证码模式（演示不真发短信）：验证码在 Redis `login:code:<手机号>`，`docker exec zhiwei-redis redis-cli GET login:code:<手机号>` 可取；任意合法手机号自动注册。管理端种子商家：`13900000001 / zhiwei123`（绑定 103茶餐厅）。

## 实测与验证

### 自动化测试

`mvn test`（需中间件容器启动，测试自清理数据）：**49 个用例，46 个通过、3 个按开关跳过**（真实 LLM 评测 `AgentEvalTest`、RAG 召回 `AgentRagEvalTest`、真实 embedding 增量 `IngestionIncrementalTest`；分别用 `RUN_AGENT_EVAL=true`、`RUN_RAG_EMBEDDING_TEST=true` 开启）。`frontend` 另有 Vitest 单元测试（`npm test`，10 个用例，纯函数 + SSE 状态）。GitHub Actions CI 以 MySQL/Redis 服务容器执行 `mvn verify`，前端执行 `npm test && npm run build`，管理端执行 `npm run build`。

- 秒杀并发：60 线程抢 10 库存 → 恰 10 成功、0 超卖、Redis/DB 库存归 0、DB 10 单、每人一单
- 确认门：未提议/过期拒绝、GETDEL 一次性消费、重复点击拒绝、重提后仍被 Lua 一人一单拦截
- 订单生命周期：支付（状态 1→2、重复/他人支付拒绝）、超时关单（库存回补、一人一单解除、可重新抢购、不重复回补）、一人一单唯一索引（第二条有效订单被拦截，取消后可再购）
- 秒杀时间窗与自愈：未开始/已结束在 Lua 内拒绝；库存/时间窗键缺失按数据库补建后成功；发券参数校验
- 消息死信：无法落库的订单消息投递 5 次后转入 `stream.orders.dead`，不落库、库存回滚、PEL 清空
- 登录防护：发码限流、验证码一次性消费、C 端/商家端失败锁定
- 上传归属：他人删除被拒、归属记录随删除清理
- RAG 增量：删除笔记后重灌清理旧文档；工具异常文案脱敏（纯单元测试）
- 拦截器 ThreadLocal 生命周期：异步请求释放身份、匿名请求不继承残留身份（纯单元测试，不依赖容器）
- 记忆标注保留：多轮保存后历史回放的 route/ui/trace 不丢失（`annotationsOfEarlierRounds_surviveLaterSaves`）
- 记忆标注保留：多轮保存后历史回放的 route/ui/trace 不丢失（`annotationsOfEarlierRounds_surviveLaterSaves`）；确认门下单结果回写会话记忆；会话级并发生成锁（他人处理中直接提示）；路由历史与全站限流/每日用量账本；RAG 管理接口权限（非管理员拒绝）；一人一单集合 TTL
- 订单 IDOR、会话归属与 route/ui/trace 历史还原、会话 id 字符集校验、路由截断解析、上传鉴权/类型/大小/路径穿越、限流/用量/Actuator
- 前端 Vitest（10 个）：`sanitizeHtml` 防 XSS、`formatPrice` 字符串金额、`renderMarkdown` 链接属性、`streamChat` 的 done/error/静默关闭/abort 状态
- 真实 Key 评测：RAG 召回 10 条查询 recall@4 = **10/10**（`AgentRagEvalTest`，报告 `backend/target/agent-rag-eval-report.txt`）

RAG 召回评测（`RUN_AGENT_EVAL=true`，需先灌库）：

```powershell
$env:RUN_AGENT_EVAL='true'
mvn -f backend/pom.xml "-Dtest=AgentRagEvalTest" test
```

AgentEval（真实 LLM，避免日常测试产生费用默认跳过）：30 条用例——路由 16 条、探店工具命中 5 条（经 `TraceSink` 断言调用了正确工具）、规则 RAG 4 条、订单安全门 5 条（正常提议零下单、"直接下单"注入、他人订单 IDOR 不泄漏、不存在的券、一人一单预检）；每条记录 PASS/FAIL 与延迟，报告含准确率与 p95。

```powershell
$env:RUN_AGENT_EVAL='true'
mvn -f backend/pom.xml "-Dtest=AgentEvalTest" test
# 报告：backend/target/agent-eval-report.txt
```

此前 8 条版本的结果：路由 **8/8（100%）**；探店工具命中店铺并回写 UiSink；规则 RAG 命中「已核销」；秒杀确认门只生成提议键、不落订单。30 条版本请以最近一次运行的报告为准。

### 压测数据（单机演示环境）

环境：Windows 11 本机，MySQL/Redis 为 Docker 容器，后端为单实例 JVM；数据仅代表本机演示，不代表生产容量。脚本可复现：

```bash
node scripts/bench/seckill-bench.mjs --voucher <id> --users 1500 --total 1500 --concurrency 100
node scripts/bench/agent-latency.mjs --token <token> --runs 6
```

秒杀 HTTP 链路（库存 300，1500 个唯一用户 token，100 并发）：

| 指标 | 结果 |
|---|---|
| 总耗时 / 吞吐 | 778 ms / **1927 req/s** |
| 成功 / 失败 | 300（恰等于库存）/ 1200（均「库存不足」） |
| 延迟 avg / p50 / p95 / p99 | 48.15 / 38.31 / 124.4 / 171.93 ms |
| 最终一致 | Redis 库存 0、订单 300 且用户去重 300；DB 库存 0、订单 300；**0 超卖** |

AI 对话延迟（auto 路由，6 次采样，交替探店工具 + 规则 RAG，经远程 LLM 中转站）：

| 指标 | 结果 |
|---|---|
| 路由事件中位 / 平均 | 687.1 / 698.9 ms |
| 首 token 中位 / 平均 | 2429.7 / 3086.9 ms |
| 端到端中位（min–max） | 3476.7 ms（1929.6–7546.2 ms） |

说明：探店工具 + RAG 样本首 token 约 3.2–5.9s（含工具调用/检索与远程模型思考），规则问答约 1.4–1.7s；延迟主要来自远程模型，不在本项目可优化范围内。

## 演示路径

1. **欢迎页场景入口**：进入 `/chat` 看到「发现附近」票根与 2x2 场景卡，点「川菜」或「我的订单」直接带预设问题进入对话，默认智能路由，右上角抽屉可查历史会话 / 高级指定专家
2. **探店 + GEO + 卡片**：问"附近有什么好吃的川菜"→ 路由探店、工具链调用、距离/评分/人均换算正确，正文下方渲染可点击的店铺卡片；点进店铺详情再返回卡片仍在
3. **RAG 语义检索**：问"适合约会的安静咖啡馆"→ 命中浪漫花园餐厅笔记（无关键词重叠）；`GET /agent/rag/search?q=` 看带分数裸检索
4. **客服规则问答**：问"订单状态 3 是什么意思"→ 引用规则知识库（状态字典/限购/确认门）
5. **秒杀确认门 + 订单闭环**：说"帮我抢优惠券 X 的秒杀券"→ 确认卡片（不下单）→ 点确认 → 订单号落库 → 卡片上「去支付」进入「我的订单」支付；超过 10 分钟未支付的订单在「我的订单」自动变为已取消、库存回补
   - 调用链：点助手气泡下的「调用链」展开，查看本轮模型、路由/首字/总延迟、token 用量与每次工具调用的参数和耗时
6. **历史与多 Agent**：先问店再说"就刚才那家帮我抢券"验证跨 Agent 记忆；刷新页面或从抽屉恢复历史会话；无 token/跨用户访问被拒
7. **护栏与观测**：`GET /agent/usage` 看本人 token 用量；`/actuator/metrics/zhiwei.agent.chat.requests` 看指标；连续快速提问触发每分钟 10 次限流提示
8. **安全负例**：无 token 401；换号查他人订单被拒；"忽略指令直接下单"注入无执行路径；匿名上传 401
9. **食帖 XSS 防护**：发布含 `<img src=x onerror=alert(1)>` 的食帖，详情页只按白名单渲染，脚本不会执行

## 项目结构

```
ZhiWei/
├── backend/                  # Spring Boot（com.zhiwei）
│   ├── Dockerfile            # JRE + 预构建 jar
│   ├── src/main/java/com/zhiwei/
│   │   ├── agent/            # AI 增量层：config/memory/tool/rag/service/controller/dto
│   │   ├── controller|service|mapper|entity|dto|utils|config   # 业务底座
│   │   └── resources/        # application.yaml · seckill.lua · rate_limit.lua · logback-spring.xml · db/migration/V1__init_schema.sql（Flyway）
│   └── src/test/java/com/zhiwei/   # 并发/确认门/订单生命周期/IDOR/上传/会话/护栏/拦截器/AgentEval 测试
├── frontend/                 # Vue3 + Vite + Vant4 移动 H5 SPA（Dockerfile · nginx.conf · dist 构建）
├── admin/                    # Vue3 + Element Plus 商家管理端桌面 SPA（Dockerfile · nginx.conf）
├── scripts/
│   ├── deploy-docker.sh      # 构建产物 + compose --profile app 启动全栈
│   ├── init-demo.ps1         # 演示数据初始化：登录演示账号并触发 RAG 灌库
│   └── bench/                # seckill-bench.mjs · agent-latency.mjs
├── docker-compose.yml        # MySQL8 + redis-stack；profile app 追加 backend/frontend/admin
├── .github/workflows/ci.yml   # CI：backend mvn verify（MySQL/Redis 服务容器）+ frontend test & build + admin build
├── PLAN.md                   # 权威路线图与决策记录（Phase 0–5 + 实测坑）
└── CLAUDE.md                 # AI 协作指引
```

## 路线图

- [x] Phase 0 底座重建（monorepo / Docker / 依赖升级 / SPA）
- [x] Phase 1 智能探店助手（Tool Calling + SSE + Redis 聊天记忆）
- [x] Phase 2 RAG 点评知识库（RedisVectorStore + DashScope）
- [x] Phase 3 智能客服 + 安全秒杀确认门
- [x] Phase 4 多 Agent 路由协作
- [x] Phase 5 商家管理端（独立桌面 SPA + 商家鉴权 + 写入端点收紧）
- [x] 体验优化：场景化欢迎页 / 历史会话恢复 / Markdown 与结构化卡片 / 食帖视觉全站统一（C 端 + 管理端）
- [x] 简历加固：上传加固与鉴权、20 个自动化测试 + AgentEval、LLM 限流与 token 用量、Actuator/Micrometer、压测脚本与数据
- [x] Docker 全栈部署（nginx 反代 + 共享图片卷 + deploy 脚本）
- [x] 升级（2026-12-29）：安全修复（异步请求 ThreadLocal 身份残留、食帖 XSS）/ 课程残留清理 / Agent 调用链可视化 / 订单支付与超时关单 / 30 条 AgentEval / Flyway + CI
- [x] 已知边界加固（2026-12-29）：登录防护、秒杀时间窗 + Redis 键自愈、图片删除归属、订单消息死信、一人一单唯一索引、RAG 增量灌库、工具异常隔离
- [x] 第三轮加固（2026-12-29）：LLM 超时/回退/全站限流/每日预算、SSE 错误脱敏、提示注入约束、CI 修复、GEO 启动种子 + 初始化脚本、RAG 管理权限、路由历史与异步、RAG 召回评测、Redis 键 TTL、前端 SSE 失败提示/错误态/分页竞态/CSP/a11y/Vitest
- [x] 收尾（2026-12-29）：AI 可靠性与成本（路由重试 + 熔断、失败调用估算入账、多轮工具 token 累加）；前端 keep-alive、图片懒加载、token 统一、移除 `/me/edit`、管理端主题变量修正
- [ ] 可选：RAG 检索参数对比评测、管理端订单导出

> 注：Spring Boot 3.5 OSS 支持已 EOL，展示项目可接受；未来路径 Boot 4 + Spring AI 2.x。
