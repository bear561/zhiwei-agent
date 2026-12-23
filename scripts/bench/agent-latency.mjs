#!/usr/bin/env node
/**
 * AI 对话延迟采样脚本（Node 18+，无第三方依赖）
 *
 * 用法：
 *   node scripts/bench/agent-latency.mjs --token benchai --runs 6
 * 说明：
 *   - 每个样本是一个独立会话（自动模式 auto），统计：
 *     routeMs（路由决策事件到达）、firstTokenMs（首个 message 文本块到达）、totalMs（done 到达）。
 *   - 默认交替两个只读问题（探店工具 / 规则 RAG），不产生写操作。
 *   - 单用户默认限流 10 次/分钟，runs 超过 10 需换 token 或等待窗口。
 * 选项：
 *   --base <url>     后端地址，默认 http://127.0.0.1:8081
 *   --token <token>  登录 token（必填，authorization 头，无 Bearer）
 *   --runs <n>       采样次数，默认 6
 */
const args = Object.fromEntries(
  process.argv.slice(2).map((arg, i, all) => (arg.startsWith('--') ? [arg.slice(2), all[i + 1]] : null)).filter(Boolean)
)
const base = (args.base || 'http://127.0.0.1:8081').replace(/\/$/, '')
const token = args.token
if (!token) {
  console.error('缺少 --token <token>')
  process.exit(1)
}
const runs = Number(args.runs || 6)
const prompts = ['附近有什么好吃的火锅？', '订单状态3是什么意思？']

const nowMs = () => Number(process.hrtime.bigint() / 1000n) / 1000
const median = arr => {
  const s = [...arr].sort((a, b) => a - b)
  const mid = Math.floor(s.length / 2)
  return s.length % 2 ? s[mid] : (s[mid - 1] + s[mid]) / 2
}
const round = n => Math.round(n * 10) / 10

async function sample(prompt, index) {
  const body = JSON.stringify({
    message: prompt,
    conversationId: `bench-${Date.now()}-${index}`,
    mode: 'auto'
  })
  const started = nowMs()
  const res = await fetch(`${base}/agent/chat`, {
    method: 'POST',
    headers: { authorization: token, 'Content-Type': 'application/json' },
    body
  })
  if (!res.ok || !res.body) throw new Error(`HTTP ${res.status}`)
  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buf = ''
  let routeMs = null
  let firstTokenMs = null
  let totalMs = null
  let chunks = 0
  let chars = 0
  let routeAgent = ''
  let error = ''

  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    buf += decoder.decode(value, { stream: true })
    let sep
    while ((sep = buf.indexOf('\n\n')) >= 0) {
      const raw = buf.slice(0, sep)
      buf = buf.slice(sep + 2)
      let event = 'message'
      const dataLines = []
      for (const line of raw.split('\n')) {
        if (line.startsWith('event:')) event = line.slice(6).trim()
        else if (line.startsWith('data:')) dataLines.push(line.slice(5).replace(/^ /, ''))
      }
      const data = dataLines.join('\n')
      const elapsed = nowMs() - started
      if (event === 'route') {
        routeMs = elapsed
        try { routeAgent = JSON.parse(data).agent } catch { /* ignore */ }
      } else if (event === 'message') {
        if (firstTokenMs == null) firstTokenMs = elapsed
        chunks++
        chars += data.length
      } else if (event === 'done') {
        totalMs = elapsed
      } else if (event === 'error') {
        error = data
      }
    }
  }
  return {
    prompt,
    agent: routeAgent,
    routeMs: round(routeMs ?? 0),
    firstTokenMs: round(firstTokenMs ?? 0),
    totalMs: round(totalMs ?? nowMs() - started),
    chunks,
    chars,
    error
  }
}

const results = []
for (let i = 0; i < runs; i++) {
  const prompt = prompts[i % prompts.length]
  const row = await sample(prompt, i + 1)
  results.push(row)
  console.log(`#${i + 1} route=${row.agent} routeMs=${row.routeMs} firstTokenMs=${row.firstTokenMs} totalMs=${row.totalMs} chars=${row.chars}${row.error ? ' error=' + row.error : ''}`)
}
const valid = results.filter(r => !r.error)
const summary = {
  runs: valid.length,
  routeFirstMs: { median: round(median(valid.map(r => r.routeMs))), avg: round(valid.reduce((a, r) => a + r.routeMs, 0) / valid.length) },
  firstTokenMs: { median: round(median(valid.map(r => r.firstTokenMs))), avg: round(valid.reduce((a, r) => a + r.firstTokenMs, 0) / valid.length) },
  totalMs: {
    median: round(median(valid.map(r => r.totalMs))),
    min: round(Math.min(...valid.map(r => r.totalMs))),
    max: round(Math.max(...valid.map(r => r.totalMs)))
  }
}
console.log(JSON.stringify(summary, null, 2))
