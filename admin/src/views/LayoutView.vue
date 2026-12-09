<template>
  <el-container style="height: 100vh">
    <el-aside width="200px" style="background: #fff; border-right: 1px solid #e4e7ed">
      <div class="logo">知味管理端</div>
      <el-menu :default-active="$route.path" router>
        <el-menu-item index="/orders">订单统计</el-menu-item>
        <el-menu-item index="/vouchers">优惠券发放</el-menu-item>
        <el-menu-item index="/shop">店铺维护</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header style="display: flex; align-items: center; justify-content: space-between; background: #fff; border-bottom: 1px solid #e4e7ed">
        <span>{{ merchant?.name || '商家' }}（店铺 #{{ merchant?.shopId }}）</span>
        <el-button size="small" @click="doLogout">退出</el-button>
      </el-header>
      <el-main>
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import http from '@/api/http'

const router = useRouter()
const merchant = ref(null)

onMounted(async () => {
  try {
    const r = await http.get('/admin/me')
    merchant.value = r.data
  } catch { /* 401 已由 http 拦截器跳登录 */ }
})

async function doLogout() {
  try { await http.post('/admin/logout') } finally {
    sessionStorage.removeItem('adminToken')
    router.replace('/login')
  }
}
</script>

<style scoped>
.logo { height: 60px; line-height: 60px; text-align: center; font-weight: 600; color: #ff6633; }
</style>