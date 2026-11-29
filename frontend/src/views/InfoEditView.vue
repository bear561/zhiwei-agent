<template>
  <div>
    <van-nav-bar title="编辑资料" left-arrow @click-left="$router.back()" />
    <van-notice-bar left-icon="info-o" text="资料保存接口尚未实现（后端无对应端点），本页为表单骨架" />
    <van-form>
      <van-cell-group inset>
        <van-field v-model="nickName" label="昵称" placeholder="请输入昵称" />
        <van-field v-model="gender" label="性别" placeholder="请选择" readonly />
        <van-field v-model="city" label="城市" placeholder="请输入城市" />
        <van-field v-model="birthday" label="生日" placeholder="请选择" readonly />
        <van-field v-model="introduce" label="简介" type="textarea" rows="2" autosize placeholder="介绍一下自己" />
      </van-cell-group>
    </van-form>
    <div class="save-bar">
      <van-button block round type="primary" disabled>保存（待实现）</van-button>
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
.save-bar { padding: 20px 16px; }
</style>
