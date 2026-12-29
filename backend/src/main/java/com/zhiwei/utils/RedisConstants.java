package com.zhiwei.utils;

public class RedisConstants {
    public static final String LOGIN_CODE_KEY = "login:code:";
    public static final Long LOGIN_CODE_TTL = 2L;
    public static final String LOGIN_USER_KEY = "login:token:";
    public static final Long LOGIN_USER_TTL = 36000L;
    // 登录防护（2026-12-29）：发码频率 / C 端与商家端登录失败次数（滑动窗口 ZSet）
    public static final String LOGIN_CODE_LIMIT_KEY = "login:code:limit:";
    public static final String LOGIN_FAIL_KEY = "login:fail:";
    public static final String LOGIN_MERCHANT_FAIL_KEY = "login:fail:merchant:";

    public static final Long CACHE_NULL_TTL = 2L;

    public static final Long CACHE_SHOP_TTL = 30L;
    public static final String CACHE_SHOP_KEY = "cache:shop:";

    public static final String LOCK_SHOP_KEY = "lock:shop:";
    public static final Long LOCK_SHOP_TTL = 10L;

    public static final String SECKILL_STOCK_KEY = "seckill:stock:";
    // 一人一单集合：seckill:order:<voucherId>，member = userId（seckill.lua 同名键）
    public static final String SECKILL_ORDER_KEY = "seckill:order:";
    public static final String BLOG_LIKED_KEY = "blog:liked:";
    public static final String FEED_KEY = "feed:";
    public static final String SHOP_GEO_KEY = "shop:geo:";
    public static final String USER_SIGN_KEY = "sign:";
    // 共同关注用的 Set：follows:<userId>
    public static final String FOLLOW_KEY = "follows:";
    // 秒杀：订单消息流与用户级分布式锁
    public static final String ORDER_STREAM_KEY = "stream.orders";
    // 订单消息死信流：投递次数超限的消息转存于此（XRANGE 可查），避免毒消息阻塞消费组
    public static final String ORDER_DEAD_STREAM_KEY = "stream.orders.dead";
    public static final String LOCK_ORDER_KEY = "lock:order:";
    // 超时关单：ZSET score = 支付截止时间戳（ms），member = orderId；锁用于多实例下单轮扫描互斥
    public static final String ORDER_DELAY_KEY = "order:delay";
    public static final String LOCK_ORDER_TIMEOUT_KEY = "lock:order:timeout";

    public static final String SHOP_TYPE_LIST = "cache:shopTypeList";

    // Agent 秒杀待确认提议键（Phase 3 确认门）：agent:confirm:<userId>:<voucherId>
    public static final String AGENT_CONFIRM_KEY = "agent:confirm:";
    public static final Long AGENT_CONFIRM_TTL = 5L;

    // 秒杀活动时间窗（毫秒时间戳 "begin:end"），seckill.lua 读取后原子判断
    public static final String SECKILL_WINDOW_KEY = "seckill:window:";
    // 上传文件归属：upload:owner:<path> = u:<userId> | m:<shopId>，删除时校验
    public static final String UPLOAD_OWNER_KEY = "upload:owner:";

    // Agent 路由决策日志（Phase 4，LIST，LPUSH+LTRIM 保留 200 条）
    public static final String AGENT_ROUTE_LOG_KEY = "agent:route:log";

    // 商家登录态（Phase 5 管理端）：login:merchant:<token> Hash
    public static final String LOGIN_MERCHANT_KEY = "login:merchant:";
    public static final Long LOGIN_MERCHANT_TTL = 720L;

    // 店铺按日订单统计（Phase 5，Hash field=yyyyMMdd）
    public static final String ADMIN_ORDER_STATS_KEY = "admin:stats:orders:";

    // Agent 每用户 LLM 调用限流（滑动窗口 ZSet，2026-12-23）
    public static final String AGENT_RATE_KEY = "agent:rate:";

    // Agent 每用户 token 用量累计（Hash：requests/promptTokens/completionTokens/totalTokens）
    public static final String AGENT_USAGE_KEY = "agent:usage:";

    // Agent 全局限流（滑动窗口 ZSet）与全局每日用量账本（Hash，键后缀 yyyyMMdd）
    public static final String AGENT_RATE_GLOBAL_KEY = "agent:rate:global";
    public static final String AGENT_USAGE_GLOBAL_KEY = "agent:usage:global:";

    // 会话级并发锁：同一 conversationId 同时只允许一条 SSE 在生成（SET NX + token，释放时比对）
    public static final String AGENT_CONV_LOCK_KEY = "agent:conv:lock:";

    // RAG 管理接口：search 按用户限流、ingest 互斥锁
    public static final String AGENT_RAG_SEARCH_RATE_KEY = "agent:rag:rate:";
    public static final String AGENT_RAG_LOCK_KEY = "agent:rag:lock";
}
