-- 秒杀资格判定（原子）：时间窗 → 库存 → 一人一单 → 预扣 → 投递订单消息
-- 1.参数列表
-- 1.1 优惠券id
local voucherId = ARGV[1]

-- 1.2 用户id
local userId = ARGV[2]

-- 1.3 订单id
local orderId = ARGV[3]

-- 1.4 当前时间（毫秒），由 Java 侧传入，避免依赖 Redis 服务器时钟
local now = tonumber(ARGV[4])

-- 2.数据key
-- 2.1 库存 key
local stockKey = 'seckill:stock:' .. voucherId
-- 2.2 订单 key（一人一单集合）
local orderKey = 'seckill:order:' .. voucherId
-- 2.3 活动时间窗 key：值为 "beginMillis:endMillis"
local windowKey = 'seckill:window:' .. voucherId

-- 3.脚本业务
-- 3.1 时间窗：缺键返回 5（活动未配置），由 Java 侧从数据库自愈后重试
local window = redis.call('get', windowKey)
if (not window) then
    return 5
end
local beginAt, endAt = window:match('(%d+):(%d+)')
if (beginAt and now < tonumber(beginAt)) then
    -- 秒杀尚未开始
    return 3
end
if (endAt and now > tonumber(endAt)) then
    -- 秒杀已结束
    return 4
end

-- 3.2 判断库存：库存键缺失返回 6（由 Java 侧按数据库库存补建后重试），否则不足返回 1
local stock = redis.call('get', stockKey)
if (not stock) then
    return 6
end
if (tonumber(stock) <= 0) then
    return 1
end

-- 3.3 判断用户是否下单
if (redis.call('sismember', orderKey, userId) == 1) then
    -- 重复下单
    return 2
end

-- 3.4 扣库存
redis.call('incrby', stockKey, -1)

-- 3.5 记录已购用户
redis.call('sadd', orderKey, userId)
-- 3.5.1 一人一单集合在活动结束 1 天后自动过期，避免永久堆积（活动结束后不再需要去重）
if (endAt) then
    redis.call('pexpireat', orderKey, tonumber(endAt) + 86400000)
end

-- 3.6 发送消息到队列中，XADD
redis.call('xadd', 'stream.orders', '*', 'userId', userId, 'voucherId', voucherId, 'id', orderId)

return 0
