<template>
  <div class="login-page">
    <div class="login-shell">
      <section class="login-intro">
        <span class="seal" aria-hidden="true"><span>知</span><span>味</span></span>
        <h1 class="brand">知味</h1>
        <p class="tagline">把店里的好味道，摆到食客眼前</p>
        <p class="intro-kicker">商家管理端</p>
      </section>

      <section class="login-panel">
        <h2 class="panel-heading">商家登录</h2>
        <el-form :model="form" label-position="top" @submit.prevent>
          <el-form-item label="手机号">
            <el-input v-model="form.phone" maxlength="11" placeholder="商家手机号" size="large" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input v-model="form.password" type="password" show-password placeholder="密码" size="large"
              @keyup.enter="doLogin" />
          </el-form-item>
          <el-button type="primary" size="large" class="login-btn" :loading="loading" @click="doLogin">登录</el-button>
        </el-form>
        <div class="seed-note">
          <span class="seed-label">演示账号</span>
          <span class="seed-value">13900000001 / zhiwei123（绑定 103茶餐厅）</span>
        </div>
      </section>
    </div>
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
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px 24px;
  background: var(--z-paper);
}

.login-shell {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 392px;
  gap: 64px;
  align-items: center;
  width: 100%;
  max-width: 900px;
}

.login-intro { display: flex; flex-direction: column; align-items: flex-start; }
.seal {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 62px;
  margin-bottom: 22px;
  border-radius: 7px;
  background: var(--z-red);
  color: #fdf7ef;
  font-family: var(--z-serif);
  font-size: 19px;
  font-weight: 700;
  line-height: 1.15;
  transform: rotate(-3deg);
  box-shadow: 3px 3px 0 rgba(27, 42, 36, 0.16);
}
.brand {
  margin: 0 0 10px;
  font-family: var(--z-serif);
  font-size: 46px;
  font-weight: 700;
  letter-spacing: 0.14em;
  line-height: 1.05;
  color: var(--z-ink);
}
.tagline { margin: 0 0 18px; font-size: 15px; letter-spacing: 0.04em; color: var(--z-ink-60); }
.intro-kicker {
  margin: 0;
  padding-top: 14px;
  border-top: 1px dashed var(--z-line);
  font-size: 12px;
  letter-spacing: 0.18em;
  color: var(--z-ink-45);
}

.login-panel {
  padding: 26px 26px 22px;
  background: var(--z-card);
  border: 1px solid var(--z-line);
  border-radius: 14px;
}
.panel-heading {
  margin: 0 0 18px;
  font-family: var(--z-serif);
  font-size: 20px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--z-ink);
}
.login-btn {
  width: 100%;
  height: 44px;
  margin-top: 4px;
  border-radius: 8px;
  font-family: var(--z-serif);
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.1em;
}

.seed-note {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 8px;
  margin-top: 18px;
  padding: 10px 12px;
  border: 1px dashed rgba(200, 68, 42, 0.42);
  border-radius: 8px;
  background: #f8ede7;
  font-size: 12px;
  line-height: 1.5;
  color: #9a6a53;
}
.seed-label { font-weight: 600; color: var(--z-red); }

@media (max-width: 820px) {
  .login-shell { grid-template-columns: 1fr; gap: 28px; max-width: 420px; }
  .login-intro { align-items: flex-start; }
  .brand { font-size: 36px; }
}
</style>
