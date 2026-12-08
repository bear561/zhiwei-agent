<template>
  <div class="chat-page">
    <van-nav-bar title="知味助手">
      <template #right>
        <span class="new-chat" @click="newConversation">新对话</span>
      </template>
    </van-nav-bar>
    <van-tabs v-model:active="mode" shrink color="#ff6633" title-active-color="#ff6633">
      <van-tab title="智能路由" name="auto" />
      <van-tab title="探店" name="explorer" />
      <van-tab title="客服" name="service" />
      <van-tab title="订单" name="order" />
    </van-tabs>

    <div ref="bodyRef" class="chat-body">
      <div v-if="messages.length === 0" class="welcome">
        <p class="hello">你好，我是知味 🍜</p>
        <p class="muted">探店模式找店看笔记，客服模式查订单问规则、提议抢券</p>
        <div class="chips">
          <van-tag v-for="q in samples" :key="q" plain type="primary" size="large" @click="send(q)">{{ q }}</van-tag>
        </div>
      </div>
      <template v-for="(m, i) in messages" :key="i">
        <div v-if="m.role === 'route'" class="route-badge">
          <van-tag type="primary" plain>已转接 · {{ agentLabel(m.agent) }}</van-tag>
          <span class="route-reason">{{ m.reason }}</span>
        </div>
        <div v-else-if="m.role === 'confirm'" class="confirm-card">
          <p class="cc-title">🎫 {{ m.proposal.voucherName }}</p>
          <p class="cc-meta">售价 {{ m.proposal.price }} 元 · 库存 {{ m.proposal.stock }}</p>
          <p class="cc-note">提议 5 分钟内有效，点击确认后才真实下单</p>
          <div v-if="m.state === 'pending'" class="cc-actions">
            <van-button size="small" type="primary" @click="doConfirm(m)">确认下单</van-button>
            <van-button size="small" @click="m.state = 'cancelled'">取消</van-button>
          </div>
          <p v-else class="cc-result" :class="m.state">
            {{ m.state === 'doing' ? '下单中…' : m.state === 'cancelled' ? '已取消' : m.result }}
          </p>
        </div>
        <div v-else class="msg-row" :class="m.role">
          <div class="bubble">
            <span v-if="m.content" class="text">{{ m.content }}</span>
            <van-loading v-else-if="m.pending" size="14" />
            <p v-if="m.error" class="error-text">{{ m.error }}</p>
          </div>
        </div>
      </template>
    </div>

    <div class="chat-input">
      <van-field v-model="draft" placeholder="和知味助手聊聊…" :disabled="streaming" @keyup.enter="send()" />
      <van-button type="primary" size="small" :disabled="streaming || !draft.trim()" @click="send()">发送</van-button>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, reactive, ref } from 'vue'
import { streamChat, confirmOrder as confirmOrderApi } from '@/api/agent'

const samples = ['附近有什么好吃的川菜？', '我的订单状态', '帮我抢一张秒杀券']
const draft = ref('')
const messages = ref([])
const streaming = ref(false)
const mode = ref('auto')
const bodyRef = ref(null)

const AGENT_LABELS = { EXPLORER: '探店专家', SERVICE: '客服专家', ORDER: '订单专家' }
const agentLabel = a => AGENT_LABELS[a] || a

// 客户端会话 id：服务端拼 userId 前缀作为记忆键；新对话即更换 id（跨模式共享记忆）
let clientId = sessionStorage.getItem('chatClientId') || newClientId()
let controller = null

function newClientId() {
  const id = crypto.randomUUID().replace(/-/g, '')
  sessionStorage.setItem('chatClientId', id)
  return id
}

function scrollBottom() {
  nextTick(() => {
    const el = bodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

async function send(text) {
  const message = (text ?? draft.value).trim()
  if (!message || streaming.value) return
  draft.value = ''
  messages.value.push({ role: 'user', content: message })
  const reply = reactive({ role: 'assistant', content: '', pending: true, error: '' })
  messages.value.push(reply)
  streaming.value = true
  scrollBottom()
  controller = new AbortController()
  await streamChat({
    message,
    conversationId: clientId,
    mode: mode.value,
    signal: controller.signal,
    onChunk: t => { reply.content += t; reply.pending = false; scrollBottom() },
    onRoute: data => {
      const r = JSON.parse(data)
      messages.value.push({ role: 'route', agent: r.agent, reason: r.reason || '' })
      scrollBottom()
    },
    onConfirm: data => {
      messages.value.push(reactive({ role: 'confirm', proposal: JSON.parse(data), state: 'pending', result: '' }))
      scrollBottom()
    },
    onDone: () => { reply.pending = false; streaming.value = false; scrollBottom() },
    onError: e => { reply.pending = false; reply.error = e.message; streaming.value = false; scrollBottom() }
  })
  // 流结束但未收到 done/error（如连接被切断）时兜底复位
  if (streaming.value) {
    reply.pending = false
    streaming.value = false
  }
}

async function doConfirm(card) {
  card.state = 'doing'
  try {
    const r = await confirmOrderApi(card.proposal.voucherId)
    card.state = 'done'
    card.result = `下单成功，订单号 ${r.data}`
  } catch (e) {
    card.state = 'failed'
    card.result = e.message
  }
  scrollBottom()
}

function newConversation() {
  controller?.abort()
  streaming.value = false
  messages.value = []
  clientId = newClientId()
}

onBeforeUnmount(() => controller?.abort())
</script>

<style scoped>
.chat-page { display: flex; flex-direction: column; height: calc(100vh - 50px); }
.new-chat { color: #ff6633; font-size: 14px; }
.chat-body { flex: 1; overflow-y: auto; padding: 12px; display: flex; flex-direction: column; gap: 10px; background: #f7f8fa; }
.welcome { margin: auto; text-align: center; padding: 0 16px; }
.hello { font-size: 18px; font-weight: 600; margin-bottom: 6px; }
.muted { color: #969799; font-size: 13px; margin-bottom: 14px; }
.chips { display: flex; flex-wrap: wrap; gap: 8px; justify-content: center; }
.chips .van-tag { cursor: pointer; }
.msg-row { display: flex; }
.msg-row.user { justify-content: flex-end; }
.msg-row.assistant { justify-content: flex-start; }
.bubble { max-width: 80%; padding: 9px 12px; border-radius: 12px; font-size: 15px; line-height: 1.5; }
.user .bubble { background: #ff6633; color: #fff; border-top-right-radius: 2px; }
.assistant .bubble { background: #fff; color: #323233; border-top-left-radius: 2px; }
.text { white-space: pre-wrap; word-break: break-word; }
.error-text { color: #ee0a24; font-size: 13px; margin-top: 4px; }
.route-badge { display: flex; align-items: center; gap: 6px; justify-content: center; }
.route-reason { color: #969799; font-size: 12px; }
.confirm-card { background: #fff; border: 1px solid #ffd8cc; border-radius: 12px; padding: 12px; }
.cc-title { font-size: 15px; font-weight: 600; margin-bottom: 4px; }
.cc-meta { font-size: 14px; color: #ff6633; margin-bottom: 4px; }
.cc-note { font-size: 12px; color: #969799; margin-bottom: 8px; }
.cc-actions { display: flex; gap: 8px; }
.cc-result { font-size: 13px; margin-top: 4px; }
.cc-result.done { color: #07c160; }
.cc-result.failed { color: #ee0a24; }
.cc-result.cancelled { color: #969799; }
.chat-input { display: flex; align-items: center; gap: 8px; padding: 8px; border-top: 1px solid #eee; background: #fff; }
.chat-input :deep(.van-field) { flex: 1; background: #f7f8fa; border-radius: 18px; }
</style>