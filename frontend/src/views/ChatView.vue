<template>
  <div class="chat-page">
    <van-nav-bar title="知味助手" />
    <div class="chat-body">
      <van-empty image="network" description="AI 对话功能将在 Phase 1 上线">
        <template #description>
          <p class="muted">智能探店助手 · RAG 知识库 · 多 Agent 路由</p>
          <p class="muted">敬请期待</p>
        </template>
      </van-empty>
    </div>
    <div class="chat-input">
      <van-field v-model="draft" placeholder="和知味助手聊聊…" disabled />
      <van-button type="primary" size="small" disabled>发送</van-button>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
const draft = ref('')
</script>

<style scoped>
.chat-page { display: flex; flex-direction: column; height: calc(100vh - 50px); }
.chat-body { flex: 1; overflow-y: auto; display: flex; align-items: center; justify-content: center; }
.chat-input { display: flex; align-items: center; gap: 8px; padding: 8px; border-top: 1px solid #eee; }
.chat-input :deep(.van-field) { flex: 1; background: #f7f8fa; border-radius: 18px; }
</style>
