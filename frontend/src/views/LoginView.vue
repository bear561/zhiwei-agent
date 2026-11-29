<template>
  <div>
    <van-nav-bar title="知味 · 登录" />
    <div class="login-box">
      <h2 class="brand">知味</h2>
      <p class="muted">懂美食，更懂你</p>
      <van-form @submit="onSubmit">
        <van-cell-group inset>
          <van-field v-model="phone" type="tel" maxlength="11" label="手机号" placeholder="请输入手机号"
            :rules="[{ pattern: /^1[3-9]\d{9}$/, message: '手机号格式错误' }]" />
          <van-field v-model="code" type="digit" maxlength="6" label="验证码" placeholder="请输入验证码"
            :rules="[{ required: true, message: '请输入验证码' }]">
            <template #button>
              <van-button size="small" type="primary" plain :disabled="counting > 0" @click.prevent="sendCode">
                {{ counting > 0 ? `${counting}s` : '获取验证码' }}
              </van-button>
            </template>
          </van-field>
        </van-cell-group>
        <div class="agree">
          <van-radio-group v-model="agreed" direction="horizontal">
            <van-radio name="1" shape="square" icon-size="14">
              <span class="muted">我已阅读并同意《用户协议》</span>
            </van-radio>
          </van-radio-group>
        </div>
        <van-button block round type="primary" native-type="submit" :loading="loading">登录</van-button>
      </van-form>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
import { sendCode as sendCodeApi, login } from '@/api/user'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const route = useRoute()
const store = useUserStore()
const phone = ref('')
const code = ref('')
const agreed = ref('')
const loading = ref(false)
const counting = ref(0)
let timer = null

async function sendCode() {
  if (!/^1[3-9]\d{9}$/.test(phone.value)) return showFailToast('手机号格式错误')
  try {
    await sendCodeApi(phone.value)
    showSuccessToast('验证码已发送')
    counting.value = 60
    timer = setInterval(() => { if (--counting.value <= 0) clearInterval(timer) }, 1000)
  } catch (e) { showFailToast(e.message) }
}

async function onSubmit() {
  if (agreed.value !== '1') return showFailToast('请先同意用户协议')
  loading.value = true
  try {
    const r = await login(phone.value, code.value)
    store.setToken(r.data)
    showSuccessToast('登录成功')
    router.replace(route.query.redirect || '/')
  } catch (e) { showFailToast(e.message) } finally { loading.value = false }
}
</script>

<style scoped>
.login-box { padding: 30px 16px; }
.brand { color: #ff6633; margin: 0; }
.agree { margin: 14px 16px; }
</style>
