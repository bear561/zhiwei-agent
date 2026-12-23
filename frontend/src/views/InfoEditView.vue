<template>
  <div class="profile-edit-page">
    <van-nav-bar title="编辑资料" left-arrow @click-left="$router.back()" />

    <div class="notice">
      <span class="notice-mark" aria-hidden="true"></span>
      <span>保存功能暂未开放，这一页先用来看资料都有哪些项。</span>
    </div>

    <van-form>
      <div class="card form-card">
        <van-cell-group>
          <van-field v-model="nickName" label="昵称" placeholder="请输入昵称" />
          <van-field v-model="gender" label="性别" placeholder="请选择" readonly />
          <van-field v-model="city" label="城市" placeholder="请输入城市" />
          <van-field v-model="birthday" label="生日" placeholder="请选择" readonly />
          <van-field v-model="introduce" label="简介" type="textarea" rows="2" autosize placeholder="介绍一下自己" />
        </van-cell-group>
      </div>
    </van-form>

    <div class="save-bar">
      <van-button block type="primary" disabled class="save-btn">保存（待实现）</van-button>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useUserStore } from '@/stores/user'

const store = useUserStore()
const nickName = ref('')
const gender = ref('')
const city = ref('')
const birthday = ref('')
const introduce = ref('')

onMounted(async () => {
  const p = await store.loadProfile()
  nickName.value = p.nickName || ''
  const info = await store.loadInfo().catch(() => null)
  if (info) {
    gender.value = info.gender === 1 ? '男' : info.gender === 2 ? '女' : ''
    city.value = info.city || ''
    birthday.value = info.birthday || ''
    introduce.value = info.introduce || ''
  }
})
</script>

<style scoped>
.profile-edit-page { padding-bottom: 16px; }

.notice {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 12px 12px 2px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f3e6c8;
  color: #7c5711;
  font-size: 12.5px;
  line-height: 1.55;
}
.notice-mark {
  flex-shrink: 0;
  width: 3px;
  height: 13px;
  margin-top: 2px;
  border-radius: 1px;
  background: var(--z-mustard);
}

.form-card { padding: 4px 4px; }
.form-card :deep(.van-cell-group) { background: transparent; }
.form-card :deep(.van-cell) { background: transparent; padding: 12px 10px; }
.form-card :deep(.van-cell::after) { border-bottom: 1px dashed var(--z-line); left: 10px; right: 10px; }
.form-card :deep(.van-cell:last-child::after) { display: none; }
.form-card :deep(.van-field__label) { width: 58px; font-size: 13px; color: var(--z-ink-60); }
.form-card :deep(.van-field__control) { font-size: 14px; color: var(--z-ink); }
.form-card :deep(.van-field__control::placeholder) { color: var(--z-ink-45); }

.save-bar { padding: 18px 12px 0; }
.save-btn { height: 44px; border-radius: 8px; font-family: var(--z-serif); font-size: 16px; font-weight: 700; letter-spacing: 0.08em; }
</style>
