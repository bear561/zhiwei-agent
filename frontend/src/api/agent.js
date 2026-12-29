import http from './http'
import router from '@/router'

export const conversations = () => http.get('/agent/conversations')
export const conversationMessages = id => http.get(`/agent/conversations/${encodeURIComponent(id)}/messages`)
export const deleteConversation = id => http.delete(`/agent/conversations/${encodeURIComponent(id)}`)
// 确认门：GETDEL 提议键后才真实下单（Phase 3）；带 conversationId 让后端把下单结果写回会话记忆
export const confirmOrder = (voucherId, conversationId) =>
  http.post('/agent/order/confirm', { voucherId, conversationId })

// SSE 必须用 fetch + ReadableStream：axios 实例不支持流式响应，EventSource 带不了 authorization 头。
// 事件契约：message 逐 chunk（data 可能多行，按 SSE 语义用 \n 重组）、route 路由决策、
// ui 结构化卡片（{shops,orders}）、confirm 秒杀提议、trace 调用链（模型/延迟/token/工具调用）、
// done 带完整 conversationId、error 带原因。
// 返回 { done, error, aborted }：done 表示收到 done 事件；error 表示已调用 onError（401/网络/非 2xx/
// 解析中断/error 事件）；aborted 表示用户主动 abort。流在既无 done 也无 error 时关闭则三者皆 false，
// 由调用方决定如何提示（ChatView 会提示“连接中断，请重试”）。
export async function streamChat({ message, conversationId, mode, onChunk, onRoute, onUi, onConfirm, onTrace, onDone, onError, signal }) {
  let resp
  try {
    resp = await fetch('/api/agent/chat', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        authorization: sessionStorage.getItem('token') || ''
      },
      body: JSON.stringify({ message, conversationId, mode }),
      signal
    })
  } catch (e) {
    if (e?.name === 'AbortError') return { done: false, error: false, aborted: true }
    onError?.(new Error('网络异常，请稍后重试'))
    return { done: false, error: true, aborted: false }
  }
  if (resp.status === 401) {
    sessionStorage.removeItem('token')
    router.replace('/login')
    onError?.(new Error('请先登录'))
    return { done: false, error: true, aborted: false }
  }
  if (!resp.ok || !resp.body) {
    onError?.(new Error(`请求失败（${resp.status}）`))
    return { done: false, error: true, aborted: false }
  }
  const reader = resp.body.getReader()
  const decoder = new TextDecoder()
  let buf = ''
  let gotDone = false
  let gotError = false
  try {
    while (true) {
      const { done: streamDone, value } = await reader.read()
      if (streamDone) break
      buf += decoder.decode(value, { stream: true })
      let sep
      while ((sep = buf.indexOf('\n\n')) >= 0) {
        const raw = buf.slice(0, sep)
        buf = buf.slice(sep + 2)
        let event = 'message'
        const dataLines = []
        for (const line of raw.split('\n')) {
          if (line.startsWith('event:')) event = line.slice(6).trim()
          else if (line.startsWith('data:')) dataLines.push(line.slice(5).replace(/^ /, '').replace(/\r$/, ''))
        }
        const data = dataLines.join('\n')
        if (event === 'message') onChunk?.(data)
        else if (event === 'route') onRoute?.(data)
        else if (event === 'ui') onUi?.(data)
        else if (event === 'confirm') onConfirm?.(data)
        else if (event === 'trace') onTrace?.(data)
        else if (event === 'done') { gotDone = true; onDone?.(data) }
        else if (event === 'error') { gotError = true; onError?.(new Error(data || '服务异常')) }
      }
    }
    // 流结束：不要求尾随 \n\n；若既没收到 done 也没收到 error，调用方会根据状态兜底提示
  } catch (e) {
    if (e?.name === 'AbortError') return { done: gotDone, error: gotError, aborted: true }
    onError?.(new Error('连接中断，请重试'))
    return { done: gotDone, error: true, aborted: false }
  }
  return { done: gotDone, error: gotError, aborted: false }
}
