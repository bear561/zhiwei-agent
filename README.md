# 知味 Agent（zhiwei-agent）

> **基于 Spring AI + Redis 的多 Agent 本地生活平台** —— 在高并发点评业务底座上叠加 AI Agent 层的求职展示项目。
> "知味" = 懂美食 + RAG 知识库双关。

- **业务底座**：短信登录、商户缓存、GEO 附近商户、Lua + Stream 异步秒杀、Feed 流、签到 Bitmap、探店笔记与关注（黑马点评 Redis 课程项目改造）
- **AI 四阶段**：智能探店助手（Tool Calling + SSE）→ RAG 点评知识库（RedisVectorStore）→ 智能客服 + 安全秒杀确认门 → 多 Agent 路由协作
- **移动 H5 SPA**：Vue3 + Vite + Vant4 全量重建，流式对话 / 模式切换 / 秒杀确认卡片

## 技术栈

| 层 | 选型 |
|---|---|
| 后端 | Spring Boot 3.5.16 · Java 21 · Spring AI 1.1.8 · MyBatis-Plus 3.5.12 · Redisson 3.52.0 · springdoc 2.8.17 |
| 前端 | C 端：Vue 3.5 · Vite 7 · Vant 4 · Pinia 3（fetch + ReadableStream 读 SSE）；管理端：Vue 3 + Element Plus 桌面 SPA |
| 中间件 | MySQL 8（Docker@3307）· redis-stack（Docker@6380，业务 + RediSearch 向量检索共用）· RedisInsight@8001 |
| 模型 | 聊天：OpenAI 兼容接口（DeepSeek 系，base-url 可换）· Embedding：阿里 DashScope `text-embedding-v4` |

## 架构

```mermaid
flowchart TB
    SPA[移动 H5 SPA<br/>Vue3 + Vant4] -->|/api 代理 · SSE| Chat[AgentChatController<br/>message/route/confirm/done/error]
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
```

**两条安全铁律**（贯穿 AI 层）：

1. **工具内绝不读 ThreadLocal**：流式工具循环跑在 Reactor 线程，`UserHolder` 不传播；Controller 在 servlet 线程取 userId 经 `toolContext` 注入，用户级 Service 方法加显式 userId 重载。
2. **LLM 不直接碰钱**：`proposeSeckill` 只写待确认提议键（TTL 5min），独立 REST 确认接口 `GETDEL` 原子取键后才调真实秒杀；订单查询校验归属，防提示注入 IDOR。

## Redis 用法全景

| 键 | 结构 | 用途 |
|---|---|---|
| `cache:shop:*` / `cache:shopTypeList` | String | 商户缓存：空值缓存防穿透、互斥锁/逻辑过期防击穿 |
| `lock:shop:*` / `lock:order:*` | String / Redisson | 缓存重建互斥锁 / 一人一单分布式锁 |
| `shop:geo:<typeId>` | GEO | 附近 5km 商户按距离排序 |
| `seckill:stock:<voucherId>` | String | 秒杀库存 Lua 原子预扣 |
| `stream.orders` | Stream | 秒杀异步下单：消费组 g1 + PEL 重试 + 启动自动建组 |
| `sign:<userId>:<yyyyMM>` | Bitmap | 签到：BITFIELD 统计连续签到 |
| `feed:<userId>` | ZSet | 关注 Feed 收件箱：score 时间戳滚动分页 |
| `blog:liked:<blogId>` | ZSet | 点赞榜：score 点赞时间 |
| `icr:<biz>:<date>` | String | 全局唯一 ID：自增序列 + 时间戳拼接 |
| `login:code:*` / `login:token:*` | String / Hash | 短信验证码（2min）/ 登录态（拦截器刷新 TTL） |
| `agent:chat:mem:<userId>:<cid>` | LIST | 聊天记忆：pipeline DEL+RPUSH+EXPIRE，窗口 40 条 / TTL 7 天，用户前缀隔离 |
| `hmdp:doc:*` + `hmdp-index` | JSON + RediSearch | RAG 向量库：HNSW + metadata 过滤（docType/area/shopId/typeId） |
| `agent:confirm:<userId>:<voucherId>` | String | 秒杀待确认提议：TTL 5min，GETDEL 确认门 |
| `agent:route:log` | LIST | 路由决策可观测性：LPUSH + LTRIM 保留 200 条 |
| `agent:rag:stats` | Hash | 灌库统计 |

## AI 层设计亮点

- **SSE 流式对话**：Spring MVC + Reactor `Flux`，事件契约 `route / message / confirm / done / error`；前端 fetch + ReadableStream（axios 不支持流、EventSource 带不了鉴权头）
- **RAG 管线**：Shop→自然语言模板、Blog→TokenTextSplitter 切块、rules.md→规则文档；确定性 id 幂等重灌；客服专家仅检索 `docType == 'rule'`；知识库与工具实时数据冲突时以工具为准
- **多 Agent 路由**：轻量 Router（无工具无记忆）few-shot 结构化输出；截断 JSON 宽容解析 + 兜底；三专家共享记忆，跨 Agent 指代（"就刚才那家，帮我抢券"）可衔接
- **human-in-the-loop 资金门**：提议/确认分离 + GETDEL 原子消费 + 过期/重复拒绝 + Lua 一人一单二道防线
- **模型解耦**：OpenAI 兼容接口，`LLM_BASE_URL` 一键换 DeepSeek 官方 / Kimi / 智谱等；embedding 独立配置

## 模型配置

| 用途 | 默认 | 环境变量 | 说明 |
|---|---|---|---|
| 聊天 | OpenAI 兼容中转站 `deepseek-v4.1-flash-1017` | `LLM_API_KEY` / `LLM_BASE_URL` | base-url 含 `/v1` 时须配 `completions-path` 避免双重 /v1 |
| Embedding | DashScope `text-embedding-v4` | `DASHSCOPE_API_KEY` | 单请求 ≤10 条，灌库按条分批；**一个索引绑定一个 embedding 模型**，换模型 = 换 index-name + 全量重灌 |

## 快速开始

环境：JDK 21 · Maven · Node · Docker（Windows/Linux/macOS 均可，仓库脚本以 Windows PowerShell 为例）。

```powershell
# 1. 中间件（MySQL8@3307 库 zhiwei 自动初始化 + redis-stack@6380）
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

# 4. 灌库（登录后）：POST /agent/rag/ingest
# 5. 浏览器 http://localhost:5173 登录玩起
```

| 端口 | 服务 |
|---|---|
| 8081 | 后端 API（Swagger：`/swagger-ui.html`） |
| 5173 | C 端移动 H5 dev server |
| 5174 | 商家管理端 dev server |
| 3307 / 6380 / 8001 | MySQL / Redis / RedisInsight |

登录为短信验证码模式（演示不真发短信）：验证码在 Redis `login:code:<手机号>`，`docker exec zhiwei-redis redis-cli GET login:code:<手机号>` 可取；任意合法手机号自动注册。

## 演示路径

1. **探店 + GEO**：问"附近有什么好吃的川菜"→ 工具链调用、距离/评分/人均换算正确
2. **RAG 语义检索**：问"适合约会的安静咖啡馆"→ 命中浪漫花园餐厅笔记（无关键词重叠）；`GET /agent/rag/search?q=` 看带分数裸检索
3. **客服规则问答**：问"订单状态 3 是什么意思"→ 引用规则知识库（状态字典/限购/确认门）
4. **秒杀确认门**：说"帮我抢优惠券 X 的秒杀券"→ 确认卡片（不下单）→ 点确认 → 订单号落库；重复确认/过期确认被拒
5. **多 Agent 路由**：默认智能路由 tab 看"已转接"徽标；先问店再说"就刚才那家帮我抢券"验证跨 Agent 记忆衔接
6. **安全负例**：无 token 401；换号查他人订单被拒；"忽略指令直接下单"注入无执行路径

## 项目结构

```
ZhiWei/
├── backend/                  # Spring Boot（com.zhiwei）
│   └── src/main/java/com/zhiwei/
│       ├── agent/            # AI 增量层：config/memory/tool/rag/service/controller/dto
│       ├── controller|service|mapper|entity|dto|utils|config   # 业务底座
│       └── resources/        # application.yaml · seckill.lua · rag/rules.md · db/hmdp.sql
├── frontend/                 # Vue3 + Vite + Vant4 移动 H5 SPA
├── admin/                    # Vue3 + Element Plus 商家管理端桌面 SPA
├── docker-compose.yml        # MySQL8 + redis-stack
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
- [ ] 加分项：Actuator + Micrometer 观测、`/agent/**` 限流（Redisson RRateLimiter）、AgentEval 黄金用例

> 注：Spring Boot 3.5 OSS 支持已 EOL，展示项目可接受；未来路径 Boot 4 + Spring AI 2.x。

## 致谢

业务底座改造自黑马程序员《Redis 入门到实战》点评项目（hm-dianping），仅用于学习展示。