-- Agent 每用户滑动窗口限流（2026-12-23）
-- KEYS[1] = agent:rate:<userId>
-- ARGV[1] = 当前毫秒时间戳, ARGV[2] = 窗口毫秒, ARGV[3] = 窗口内上限, ARGV[4] = 本次请求成员
local key = KEYS[1]
local now = tonumber(ARGV[1])
local window = tonumber(ARGV[2])
local limit = tonumber(ARGV[3])
local member = ARGV[4]

-- 清理窗口外的历史请求
redis.call('ZREMRANGEBYSCORE', key, '-inf', now - window)
local count = redis.call('ZCARD', key)
if count >= limit then
    return 0
end
redis.call('ZADD', key, now, member)
redis.call('PEXPIRE', key, window)
return 1
