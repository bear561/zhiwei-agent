#!/usr/bin/env node
/**
 * 秒杀 HTTP 压测脚本（Node 18+，无第三方依赖）
 *
 * 用法：
 *   node scripts/bench/seckill-bench.mjs --voucher 15 --token-prefix bench --users 1500 --concurrency 100
 * 说明：
 *   - 每个 userId 对应一个 token（token 名默认 bench1..benchN，id 在 Redis 预置），
 *     默认 total = users，每个 token 只发 1 次请求，避免重复下单干扰成功率统计。
 *   - 输出 QPS、成功数、失败原因分布、延迟均值/P50/P95/P99（毫秒）。
 * 选项：
 *   --base <url>           后端地址，默认 http://127.0.0.1:8081
 *   --voucher <id>         秒杀券 ID（必填）
 *   --token-prefix <p>     token 前缀，默认 bench（token = 前缀 + 序号）
 *   --users <n>            唯一 token 数，默认 1000
 *   --total <n>            总请求数，默认等于 users
 *   --concurrency <n>      并发数，默认 100
 */
const args = Object.fromEntries(
  process.argv.slice(2).map((arg, i, all) => (arg.startsWith('--') ? [arg.slice(2), all[i + 1]] : null)).filter(Boolean)
)
const base = (args.base || 'http://127.0.0.1:8081').replace(/\/$/, '')
const voucher = args.voucher
if (!voucher) {
  console.error('缺少 --voucher <id>')
  process.exit(1)
}
const tokenPrefix = args['token-prefix'] || 'bench'
const users = Number(args.users || 1000)
const total = Number(args.total || users)
const concurrency = Number(args.concurrency || 100)
const tokens = Array.from({ length: users }, (_, i) => `${tokenPrefix}${i + 1}`)

const latencies = []
const errors = {}
let successes = 0
let next = 0

async function worker() {
  while (true) {
    const i = next++
    if (i >= total) return
    const started = process.hrtime.bigint()
    let ok = false
    let msg = 'unknown'
    try {
      const res = await fetch(`${base}/voucher-order/seckill/${voucher}`, {
        method: 'POST',
        headers: { authorization: tokens[i % tokens.length] }
      })
      const body = await res.json().catch(() => ({}))
      ok = body.success === true
      msg = ok ? 'success' : body.errorMsg || `http_${res.status}`
    } catch (e) {
      msg = `network:${e.message}`
    }
    latencies.push(Number(process.hrtime.bigint() - started) / 1e6)
    if (ok) successes++
    else errors[msg] = (errors[msg] || 0) + 1
  }
}

const percentile = (arr, p) => {
  if (!arr.length) return 0
  const sorted = [...arr].sort((a, b) => a - b)
  return sorted[Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length))]
}
const round = n => Math.round(n * 100) / 100

const start = process.hrtime.bigint()
await Promise.all(Array.from({ length: concurrency }, () => worker()))
const elapsedMs = Number(process.hrtime.bigint() - start) / 1e6
const summary = {
  voucher: Number(voucher),
  users,
  total,
  concurrency,
  elapsedMs: round(elapsedMs),
  qps: round(total / (elapsedMs / 1000)),
  success: successes,
  failed: total - successes,
  successRate: `${round((successes / total) * 100)}%`,
  latencyMs: {
    avg: round(latencies.reduce((a, b) => a + b, 0) / latencies.length),
    p50: round(percentile(latencies, 50)),
    p95: round(percentile(latencies, 95)),
    p99: round(percentile(latencies, 99)),
    max: round(Math.max(...latencies))
  },
  errors
}
console.log(JSON.stringify(summary, null, 2))
