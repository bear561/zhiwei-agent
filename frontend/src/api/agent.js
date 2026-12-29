import http from './http'
import router from '@/router'

export const conversations = () => http.get('/agent/conversations')
export const conversationMessages = id => http.get(`/agent/conversations/${encodeURIComponent(id)}/messages`)
export const deleteConversation = id => http.delete(`/agent/conversations/${encodeURIComponent(id)}`)
// 确认门：GETDEL 提议键后才真实下单（Phase 3）
export const confirmOrder = voucherId => http.post('/agent/order/confirm', { voucherId })

// SSE 必须用 fetch + ReadableStream：axios 实例不支持流式响应，EventSource 带不了 authorization 头。
// 事件契约：message 逐 chunk（data 可能多行，按 SSE 语义用 \n 重组）、route 路由决策、
// ui 结构化卡片（{shops,orders}）、confirm 秒杀提议、trace 调用链（模型/延迟/token/工具调用）、
// done 带完整 conversationId、error 带原因。
// 返回 { finished }：true 表示正常读到流结束（收到 done/error 或流关闭）。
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
    if (e.name !== 'AbortError') onError?.(new Error('网络异常，请稍后重试'))
    return
  }
  if (resp.status === 401) {
    sessionStorage.removeItem('token')
    router.replace('/login')
    onError?.(new Error('请先登录'))
    return
  }
  if (!resp.ok || !resp.body) {
    onError?.(new Error(`请求失败（${resp.status}）`))
    return
  }
  const reader = resp.body.getReader()
  const decoder = new TextDecoder()
  let buf = ''
  try {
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
          else if (line.startsWith('data:')) dataLines.push(line.slice(5).replace(/^ /, '').replace(/\r$/, ''))
        }
        const data = dataLines.join('\n')
        if (event === 'message') onChunk?.(data)
        else if (event === 'route') onRoute?.(data)
        else if (event === 'ui') onUi?.(data)
        else if (event === 'confirm') onConfirm?.(data)
        else if (event === 'trace') onTrace?.(data)
        else if (event === 'done') onDone?.(data)
        else if (event === 'error') onError?.(new Error(data || '服务异常'))
      }
    }
    // 流正常结束：事件解析不再依赖尾随 \n\n，这里已读完 body
  } catch (e) {
    if (e.name !== 'AbortError') onError?.(new Error('连接中断，请重试'))
  }
}
