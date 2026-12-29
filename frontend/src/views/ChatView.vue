<template>
  <div class="chat-page">
    <van-nav-bar :title="navTitle" class="chat-nav">
      <template #right>
        <div class="nav-actions">
          <span class="new-chat" @click="newConversation">新对话</span>
          <van-icon name="bars" size="20" class="menu-icon" @click="openDrawer" />
        </div>
      </template>
    </van-nav-bar>

    <div ref="bodyRef" class="chat-body">
      <div v-if="restoring" class="restoring">
        <van-loading size="20" />
      </div>
      <ChatWelcome v-else-if="messages.length === 0" @select="p => send(p)" />
      <template v-for="(m, i) in messages" :key="i">
        <div v-if="m.role === 'confirm'" class="confirm-card">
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
          <div v-if="m.state === 'done'" class="cc-actions">
            <van-button size="small" plain @click="$router.push({ path: '/orders', query: { expect: String(m.orderId) } })">去支付</van-button>
          </div>
        </div>
        <div v-else class="msg-row" :class="m.role">
          <div class="msg-col">
            <div v-if="m.route" class="route-badge">
              <span class="route-agent">由 {{ agentLabel(m.route.agent) }} 处理</span>
              <span v-if="m.route.reason" class="route-reason">{{ m.route.reason }}</span>
            </div>
            <div class="bubble">
              <template v-if="m.role === 'assistant'">
                <div v-if="m.content" class="md" v-html="renderMarkdown(m.content)"></div>
                <van-loading v-else-if="m.pending" size="14" />
                <p v-if="m.error" class="error-text">{{ m.error }}</p>
              </template>
              <span v-else class="text">{{ m.content }}</span>
            </div>
            <ChatUiCards v-if="m.ui" :ui="m.ui" />
            <div v-if="m.trace" class="trace">
              <span class="trace-toggle" @click="m.traceOpen = !m.traceOpen">
                {{ m.traceOpen ? '收起调用链' : `调用链 · ${m.trace.tools?.length || 0} 次工具 · ${ms(m.trace.latency?.totalMs)}` }}
              </span>
              <div v-if="m.traceOpen" class="trace-body">
                <div class="trace-row"><span>模型</span><b>{{ m.trace.model }}</b></div>
                <div class="trace-row">
                  <span>延迟</span>
                  <b>路由 {{ ms(m.trace.latency?.routeMs) }} · 首字 {{ ms(m.trace.latency?.firstChunkMs) }} · 总计 {{ ms(m.trace.latency?.totalMs) }}</b>
                </div>
                <div class="trace-row">
                  <span>Token</span>
                  <b>输入 {{ m.trace.usage?.promptTokens ?? 0 }} / 输出 {{ m.trace.usage?.completionTokens ?? 0 }}</b>
                </div>
                <div v-if="m.trace.tools?.length" class="trace-tools">
                  <div v-for="(t, j) in m.trace.tools" :key="j" class="trace-tool" :class="{ failed: !t.ok }">
                    <span class="trace-tool-name">{{ t.name }}</span>
                    <span class="trace-tool-ms">{{ t.durationMs }} ms</span>
                    <span v-if="t.error" class="trace-tool-err">{{ t.error }}</span>
                    <span v-else class="trace-tool-args">{{ t.args }}</span>
                  </div>
                </div>
                <div v-else class="trace-row"><span>工具</span><b>未调用（直接回答）</b></div>
              </div>
            </div>
          </div>
        </div>
      </template>
    </div>

    <div class="chat-input">
      <van-field v-model="draft" placeholder="和知味助手聊聊…" :disabled="streaming" :border="false"
        @keydown.enter="onEnter" />
      <van-button v-if="streaming" size="small" class="stop-btn" @click="stop">停止</van-button>
      <van-button v-else size="small" type="primary" class="send-btn" :disabled="!draft.trim()"
        @click="send()">发送</van-button>
    </div>

    <van-popup v-model:show="showDrawer" position="right" round :style="{ width: '82%', height: '100%' }">
      <div class="drawer">
        <div class="drawer-head">
          <span class="drawer-title">对话记录</span>
          <van-button size="small" type="primary" @click="newConversation">新对话</van-button>
        </div>
        <div class="drawer-body">
          <van-empty v-if="!history.length" description="暂无历史对话" image-size="56" />
          <van-swipe-cell v-for="c in history" :key="c.id">
            <van-cell :title="c.title" :label="c.lastActiveAt" clickable :class="{ active: c.id === currentId }"
              @click="openConversation(c)" />
            <template #right>
              <van-button square type="danger" text="删除" class="swipe-del" @click="removeConversation(c)" />
            </template>
          </van-swipe-cell>
        </div>
        <div class="drawer-foot">
          <div class="expert-title">指定专家</div>
          <van-radio-group v-model="expertMode" direction="horizontal">
            <van-radio name="auto">智能路由</van-radio>
            <van-radio name="explorer">探店</van-radio>
            <van-radio name="service">客服</van-radio>
            <van-radio name="order">订单</van-radio>
          </van-radio-group>
          <p class="muted small">默认智能路由；指定专家仅用于高级调试</p>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import {
  streamChat,
  confirmOrder as confirmOrderApi,
  conversations,
  conversationMessages,
  deleteConversation
} from '@/api/agent'
import { renderMarkdown } from '@/utils/markdown'
import ChatWelcome from '@/components/ChatWelcome.vue'
import ChatUiCards from '@/components/ChatUiCards.vue'

const STORAGE_KEY = 'chatClientId'
const AGENT_LABELS = { EXPLORER: '探店专家', SERVICE: '客服专家', ORDER: '订单专家' }
const agentLabel = a => AGENT_LABELS[a] || a
const ms = v => (v == null ? '-' : `${v} ms`)

const draft = ref('')
const messages = ref([])
const streaming = ref(false)
const expertMode = ref('auto')
const bodyRef = ref(null)
const showDrawer = ref(false)
const history = ref([])
const restoring = ref(true)

// 当前会话 id：优先 localStorage（刷新/新标签页可恢复）；首次发送前为客户端裸 id，done 后更新为服务端完整 id
let conversationId = localStorage.getItem(STORAGE_KEY) || newClientId()
const currentId = ref(conversationId)
let controller = null

function newClientId() {
  const id = randomId()
  localStorage.setItem(STORAGE_KEY, id)
  return id
}

// crypto.randomUUID 只在安全上下文（HTTPS/localhost）存在；局域网 IP 或真机联调时降级到 getRandomValues
function randomId() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID().replace(/-/g, '')
  }
  const bytes = new Uint8Array(16)
  crypto.getRandomValues(bytes)
  return Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('')
}

// 中文输入法用回车确认拼音时不发送（composition 期间的 keydown 不触发）
function onEnter(e) {
  if (e.isComposing || e.keyCode === 229) return
  send()
}

const navTitle = computed(() => {
  const first = messages.value.find(m => m.role === 'user')
  if (!first) return '知味助手'
  const t = first.content.replace(/\s+/g, ' ').trim()
  return t.length > 12 ? t.slice(0, 12) + '…' : t
})

function scrollBottom() {
  nextTick(() => {
    const el = bodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

function toViewMessages(list) {
  return (list || []).map(m => ({
    role: m.role,
    content: m.content || '',
    pending: false,
    error: '',
    route: m.route || null,
    ui: m.ui || null,
    trace: m.trace || null,
    traceOpen: false
  }))
}

onMounted(async () => {
  // 服务端完整 id（userId:客户端id）才可查询历史消息；过期/换号访问失败时静默回到欢迎页
  if (conversationId.includes(':')) {
    try {
      const r = await conversationMessages(conversationId)
      messages.value = toViewMessages(r.data)
    } catch (e) {
      // 忽略：会话已过期或不属于当前用户
    }
  }
  restoring.value = false
  scrollBottom()
})

async function send(text) {
  const message = (text ?? draft.value).trim()
  if (!message || streaming.value) return
  draft.value = ''
  messages.value.push({ role: 'user', content: message })
  const reply = reactive({ role: 'assistant', content: '', pending: true, error: '', route: null, ui: null, trace: null, traceOpen: false })
  messages.value.push(reply)
  streaming.value = true
  scrollBottom()
  controller = new AbortController()
  const status = await streamChat({
    message,
    conversationId,
    mode: expertMode.value,
    signal: controller.signal,
    onChunk: t => { reply.content += t; reply.pending = false; scrollBottom() },
    onRoute: data => {
      try { reply.route = JSON.parse(data) } catch (e) { /* 忽略坏事件 */ }
      scrollBottom()
    },
    onUi: data => {
      try { reply.ui = JSON.parse(data) } catch (e) { /* 忽略坏事件 */ }
      scrollBottom()
    },
    onConfirm: data => {
      try {
        messages.value.push(reactive({ role: 'confirm', proposal: JSON.parse(data), state: 'pending', result: '' }))
      } catch (e) { /* 忽略坏事件 */ }
      scrollBottom()
    },
    onTrace: data => {
      try { reply.trace = JSON.parse(data) } catch (e) { /* 忽略坏事件 */ }
    },
    onDone: id => {
      if (id) {
        conversationId = id
        currentId.value = id
        localStorage.setItem(STORAGE_KEY, id)
      }
      reply.pending = false
      streaming.value = false
      scrollBottom()
    },
    onError: e => {
      reply.pending = false
      reply.error = e.message
      streaming.value = false
      scrollBottom()
    }
  })
  // 统一收尾：用户主动停止不提示；已有 onError 不重复提示；
  // 流在既没 done 也没 error 的情况下结束，视为连接中断（不能静默留下空气泡）
  if (!status.aborted && !status.done && !status.error) {
    reply.error = reply.error || '连接中断，请重试'
  }
  reply.pending = false
  streaming.value = false
  scrollBottom()
}

function stop() {
  controller?.abort()
}

async function doConfirm(card) {
  card.state = 'doing'
  try {
    const r = await confirmOrderApi(card.proposal.voucherId, conversationId)
    card.state = 'done'
    card.orderId = r.data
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
  draft.value = ''
  conversationId = newClientId()
  currentId.value = conversationId
  showDrawer.value = false
}

async function openDrawer() {
  showDrawer.value = true
  try {
    const r = await conversations()
    history.value = r.data || []
  } catch (e) {
    showFailToast(e.message)
  }
}

async function openConversation(c) {
  showDrawer.value = false
  if (c.id === currentId.value && messages.value.length) return
  controller?.abort()
  streaming.value = false
  try {
    const r = await conversationMessages(c.id)
    messages.value = toViewMessages(r.data)
    conversationId = c.id
    currentId.value = c.id
    localStorage.setItem(STORAGE_KEY, c.id)
    scrollBottom()
  } catch (e) {
    showFailToast(e.message)
  }
}

async function removeConversation(c) {
  try {
    await deleteConversation(c.id)
    history.value = history.value.filter(h => h.id !== c.id)
    if (c.id === currentId.value) {
      messages.value = []
      conversationId = newClientId()
      currentId.value = conversationId
    }
    showSuccessToast('已删除')
  } catch (e) {
    showFailToast(e.message)
  }
}

onBeforeUnmount(() => controller?.abort())
</script>

<style scoped>
/* 视觉系统：食帖与点菜单 —— 青瓷纸面 / 松墨 / 朱砂印 / 竹青 / 姜黄 */
.chat-page,
.drawer {
  --serif: "Songti SC", "STSong", "Noto Serif CJK SC", "Source Han Serif SC", "SimSun", serif;
  --sans: -apple-system, BlinkMacSystemFont, "PingFang SC", "HarmonyOS Sans SC", "Microsoft YaHei", "Helvetica Neue", sans-serif;
  --ink: #1b2a24;
  --paper: #edf1ea;
  --card: #fbfcf8;
  --red: #c8442a;
  --jade: #2e6b58;
  --mustard: #d39a2c;
}

.chat-page {
  --van-primary-color: var(--red);
  display: flex;
  flex-direction: column;
  height: calc(100vh - 50px);
  background: var(--paper);
  color: var(--ink);
  font-family: var(--sans);
}

/* 顶栏 */
.chat-nav {
  --van-nav-bar-background: var(--paper);
  --van-nav-bar-title-text-color: var(--ink);
  --van-nav-bar-icon-color: var(--ink);
  --van-nav-bar-height: 46px;
  flex-shrink: 0;
}
.chat-nav::after { border-bottom-color: rgba(27, 42, 36, 0.12) !important; }
.chat-nav :deep(.van-nav-bar__title) {
  font-family: var(--serif);
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--ink);
}
.nav-actions { display: flex; align-items: center; gap: 12px; padding-right: 2px; }
.new-chat {
  padding: 3px 10px;
  border: 1px solid rgba(27, 42, 36, 0.26);
  border-radius: 999px;
  font-size: 12.5px;
  line-height: 1.4;
  color: var(--ink);
  cursor: pointer;
}
.new-chat:active { background: #e2e8df; }
.menu-icon { cursor: pointer; padding: 4px; }

/* 消息区 */
.chat-body { flex: 1; overflow-y: auto; padding: 16px 16px 20px; display: flex; flex-direction: column; gap: 14px; }
.restoring { margin: auto; }

.msg-row { display: flex; }
.msg-row.user { justify-content: flex-end; }
.msg-row.assistant { justify-content: flex-start; }
.msg-col { display: flex; flex-direction: column; max-width: 88%; min-width: 0; }
.msg-row.user .msg-col { align-items: flex-end; }
.msg-row.assistant .msg-col { align-items: flex-start; }

.bubble { padding: 10px 14px; border-radius: 12px; font-size: 15px; line-height: 1.65; word-break: break-word; }
.user .bubble { background: var(--ink); color: #f7f5ee; border-top-right-radius: 3px; }
.assistant .bubble {
  background: var(--card);
  color: var(--ink);
  border: 1px solid rgba(27, 42, 36, 0.1);
  border-top-left-radius: 3px;
}
.text { white-space: pre-wrap; }
.error-text { color: var(--red); font-size: 13px; margin: 4px 0 0; }

/* 路由徽标：竹青小签 */
.route-badge { display: flex; align-items: center; gap: 6px; margin: 0 1px 6px; }
.route-agent {
  padding: 2px 7px;
  border-radius: 4px;
  background: #dbe8e1;
  color: #235849;
  font-family: var(--serif);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.02em;
}
.route-reason { font-size: 12px; color: rgba(27, 42, 36, 0.46); }

/* 调用链面板：可折叠的小字记录 */
.trace { margin: 4px 1px 0; max-width: 100%; }
.trace-toggle {
  font-size: 11.5px;
  color: var(--jade);
  cursor: pointer;
  user-select: none;
}
.trace-body {
  margin-top: 4px;
  padding: 8px 10px;
  background: rgba(46, 107, 88, 0.06);
  border: 1px solid rgba(46, 107, 88, 0.18);
  border-radius: 8px;
  font-size: 11.5px;
  line-height: 1.6;
  color: rgba(27, 42, 36, 0.72);
}
.trace-row { display: flex; gap: 8px; }
.trace-row span { flex-shrink: 0; color: rgba(27, 42, 36, 0.46); }
.trace-row b { font-weight: 500; word-break: break-all; }
.trace-tools { margin-top: 5px; padding-top: 5px; border-top: 1px dashed rgba(46, 107, 88, 0.25); display: flex; flex-direction: column; gap: 3px; }
.trace-tool { display: flex; flex-wrap: wrap; gap: 0 6px; align-items: baseline; }
.trace-tool-name { font-family: ui-monospace, Menlo, Consolas, monospace; color: var(--ink); }
.trace-tool-ms { color: rgba(27, 42, 36, 0.46); }
.trace-tool-args { color: rgba(27, 42, 36, 0.55); word-break: break-all; }
.trace-tool.failed .trace-tool-name { color: var(--red); }
.trace-tool-err { color: var(--red); word-break: break-all; }

/* Markdown 正文 */
.md { font-size: 15px; line-height: 1.65; word-break: break-word; }
.md :deep(p) { margin: 0 0 8px; }
.md :deep(p:last-child) { margin-bottom: 0; }
.md :deep(h1), .md :deep(h2), .md :deep(h3), .md :deep(h4) {
  font-family: var(--serif);
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.02em;
  margin: 12px 0 5px;
}
.md :deep(h1:first-child), .md :deep(h2:first-child), .md :deep(h3:first-child), .md :deep(h4:first-child) { margin-top: 0; }
.md :deep(ul), .md :deep(ol) { margin: 4px 0 8px; padding-left: 18px; }
.md :deep(li) { margin: 2px 0; }
.md :deep(li::marker) { color: var(--red); }
.md :deep(code) { background: #edf1ea; border-radius: 3px; padding: 1px 4px; font-size: 13px; }
.md :deep(pre) { background: var(--ink); color: #f1efe6; border-radius: 8px; padding: 10px; overflow-x: auto; margin: 6px 0; }
.md :deep(pre code) { background: transparent; color: inherit; padding: 0; }
.md :deep(a) { color: var(--red); }
.md :deep(strong) { font-weight: 600; }
.md :deep(blockquote) { border-left: 2px solid var(--mustard); margin: 6px 0; padding-left: 9px; color: rgba(27, 42, 36, 0.66); }
.md :deep(table) { border-collapse: collapse; font-size: 13px; margin: 6px 0; }
.md :deep(th), .md :deep(td) { border: 1px solid rgba(27, 42, 36, 0.14); padding: 3px 7px; }
.md :deep(th) { background: #edf1ea; font-weight: 600; }
.md :deep(hr) { border: none; border-top: 1px dashed rgba(27, 42, 36, 0.18); margin: 10px 0; }

/* 秒杀确认卡：票根样式 */
.confirm-card {
  padding: 14px;
  background: var(--card);
  border: 1px dashed rgba(200, 68, 42, 0.55);
  border-radius: 10px;
  box-shadow: inset 0 0 0 1px rgba(27, 42, 36, 0.04);
}
.cc-title { margin: 0 0 6px; font-family: var(--serif); font-size: 17px; font-weight: 700; letter-spacing: 0.02em; color: var(--ink); }
.cc-meta { margin: 0 0 8px; padding-bottom: 8px; border-bottom: 1px dashed rgba(27, 42, 36, 0.16); font-size: 14px; font-weight: 600; color: var(--red); }
.cc-note { margin: 0 0 10px; font-size: 12px; color: rgba(27, 42, 36, 0.5); }
.cc-actions { display: flex; gap: 8px; }
.cc-actions :deep(.van-button) { border-radius: 6px; }
.cc-actions :deep(.van-button--primary) { background: var(--red); border-color: var(--red); color: #fff7ef; }
.cc-result { font-size: 13px; margin: 4px 0 0; }
.cc-result.done { color: var(--jade); }
.cc-result.failed { color: var(--red); }
.cc-result.cancelled { color: rgba(27, 42, 36, 0.46); }

/* 输入区 */
.chat-input {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px calc(10px + env(safe-area-inset-bottom, 0px));
  border-top: 1px solid rgba(27, 42, 36, 0.1);
  background: var(--paper);
}
.chat-input :deep(.van-field) {
  flex: 1;
  min-height: 38px;
  padding: 9px 12px;
  background: var(--card);
  border: 1px solid rgba(27, 42, 36, 0.16);
  border-radius: 10px;
}
.chat-input :deep(.van-field__control) { color: var(--ink); line-height: 20px; }
.chat-input :deep(.van-field__control::placeholder) { color: rgba(27, 42, 36, 0.4); }
.chat-input :deep(.van-button) { flex-shrink: 0; height: 38px; padding: 0 16px; border-radius: 10px; font-size: 14px; }
.send-btn { background: var(--red) !important; border-color: var(--red) !important; color: #fff7ef !important; }
.stop-btn { background: transparent !important; border: 1px solid rgba(27, 42, 36, 0.3) !important; color: var(--ink) !important; }

/* 抽屉：对话记录 */
.drawer {
  --van-primary-color: var(--red);
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--paper);
  color: var(--ink);
  font-family: var(--sans);
}
.drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 16px 14px;
  border-bottom: 1px solid rgba(27, 42, 36, 0.1);
}
.drawer-title { font-family: var(--serif); font-size: 19px; font-weight: 700; letter-spacing: 0.03em; color: var(--ink); }
.drawer-head :deep(.van-button) { height: 30px; border-radius: 8px; font-size: 13px; background: var(--red); border-color: var(--red); color: #fff7ef; }
.drawer-body { flex: 1; overflow-y: auto; }
.drawer-body :deep(.van-cell) { background: transparent; color: var(--ink); }
.drawer-body :deep(.van-cell::after) { border-bottom-color: rgba(27, 42, 36, 0.08); }
.drawer-body :deep(.van-cell__title) { font-size: 14.5px; }
.drawer-body :deep(.van-cell__label) { color: rgba(27, 42, 36, 0.45); }
.drawer-body :deep(.van-cell.active) { background: #f4e4dc; box-shadow: inset 3px 0 0 var(--red); }
.drawer-body :deep(.van-cell.active .van-cell__title) { color: #a2361f; font-weight: 600; }
.swipe-del { height: 100%; background: var(--red) !important; border-color: var(--red) !important; }

.drawer-foot {
  flex-shrink: 0;
  padding: 12px 16px calc(16px + env(safe-area-inset-bottom, 0px));
  border-top: 1px solid rgba(27, 42, 36, 0.1);
  background: var(--card);
}
.expert-title { margin-bottom: 8px; font-family: var(--serif); font-size: 14px; font-weight: 700; letter-spacing: 0.02em; color: var(--ink); }
.drawer-foot :deep(.van-radio-group) { display: flex; flex-wrap: wrap; gap: 8px 14px; }
.drawer-foot :deep(.van-radio__label) { color: var(--ink); font-size: 13px; }
.small { font-size: 12px; margin: 8px 0 0; }
.muted { color: rgba(27, 42, 36, 0.46); }

@media (prefers-reduced-motion: reduce) {
  .new-chat, .menu-icon { transition: none; }
}
</style>
