<template>
  <div class="chat-page">
    <van-nav-bar title="知味助手">
      <template #right>
        <span class="new-chat" @click="newConversation">新对话</span>
      </template>
    </van-nav-bar>

    <div ref="bodyRef" class="chat-body">
      <div v-if="messages.length === 0" class="welcome">
        <p class="hello">你好，我是知味 🍜</p>
        <p class="muted">可以问我附近店铺、优惠券、热门探店笔记，也能帮你签到</p>
        <div class="chips">
          <van-tag v-for="q in samples" :key="q" plain type="primary" size="large" @click="send(q)">{{ q }}</van-tag>
        </div>
      </div>
      <div v-for="(m, i) in messages" :key="i" class="msg-row" :class="m.role">
        <div class="bubble">
          <span v-if="m.content" class="text">{{ m.content }}</span>
          <van-loading v-else-if="m.pending" size="14" />
          <p v-if="m.error" class="error-text">{{ m.error }}</p>
        </div>
      </div>
    </div>

    <div class="chat-input">
      <van-field v-model="draft" placeholder="和知味助手聊聊…" :disabled="streaming" @keyup.enter="send()" />
      <van-button type="primary" size="small" :disabled="streaming || !draft.trim()" @click="send()">发送</van-button>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, reactive, ref } from 'vue'
import { streamChat } from '@/api/agent'

const samples = ['附近有什么好吃的川菜？', '推荐几篇热门探店笔记', '帮我签到']
const draft = ref('')
const messages = ref([])
const streaming = ref(false)
const bodyRef = ref(null)

// 客户端会话 id：服务端拼 userId 前缀作为记忆键；新对话即更换 id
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
    signal: controller.signal,
    onChunk: t => { reply.content += t; reply.pending = false; scrollBottom() },
    onDone: () => { reply.pending = false; streaming.value = false; scrollBottom() },
    onError: e => { reply.pending = false; reply.error = e.message; streaming.value = false; scrollBottom() }
  })
  // 流结束但未收到 done/error（如连接被切断）时兜底复位
  if (streaming.value) {
    reply.pending = false
    streaming.value = false
  }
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
.chat-input { display: flex; align-items: center; gap: 8px; padding: 8px; border-top: 1px solid #eee; background: #fff; }
.chat-input :deep(.van-field) { flex: 1; background: #f7f8fa; border-radius: 18px; }
</style>