<template>
  <div class="login-wrap">
    <el-card class="login-card">
      <h2 class="brand">知味 Agent · 商家管理端</h2>
      <el-form :model="form" label-width="70px" @submit.prevent>
        <el-form-item label="手机号">
          <el-input v-model="form.phone" maxlength="11" placeholder="商家手机号" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password placeholder="密码" @keyup.enter="doLogin" />
        </el-form-item>
        <el-button type="primary" style="width: 100%" :loading="loading" @click="doLogin">登录</el-button>
      </el-form>
      <p class="tip">演示种子商家：13900000001 / zhiwei123（绑定 103茶餐厅）</p>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import http from '@/api/http'

const router = useRouter()
const form = reactive({ phone: '', password: '' })
const loading = ref(false)

async function doLogin() {
  if (!form.phone || !form.password) return ElMessage.warning('请填写手机号和密码')
  loading.value = true
  try {
    const r = await http.post('/admin/login', form)
    sessionStorage.setItem('adminToken', r.data)
    ElMessage.success('登录成功')
    router.replace('/')
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-wrap { display: flex; align-items: center; justify-content: center; height: 100vh; }
.login-card { width: 400px; }
.brand { color: #ff6633; margin: 0 0 18px; font-size: 20px; }
.tip { color: #909399; font-size: 12px; margin: 14px 0 0; }
</style>