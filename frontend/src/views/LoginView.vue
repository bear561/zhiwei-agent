<template>
  <div class="login-page">
    <div class="mast">
      <div class="seal" aria-hidden="true"><span>知</span><span>味</span></div>
      <h1 class="brand">知味</h1>
      <p class="tagline">懂美食，更懂你</p>
    </div>

    <van-form @submit="onSubmit">
      <div class="form-card">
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
      </div>

      <div class="agree">
        <van-radio-group v-model="agreed" direction="horizontal">
          <van-radio name="1" shape="square" icon-size="14">
            <span class="agree-text">我已阅读并同意《用户协议》</span>
          </van-radio>
        </van-radio-group>
      </div>

      <div class="submit-wrap">
        <van-button block type="primary" native-type="submit" :loading="loading" class="login-btn">登录</van-button>
      </div>
    </van-form>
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
.login-page { padding: 44px 20px 24px; }

.mast { display: flex; flex-direction: column; align-items: flex-start; margin: 0 4px 30px; }
.seal {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 54px;
  margin-bottom: 18px;
  border-radius: 6px;
  background: var(--z-red);
  color: #fdf7ef;
  font-family: var(--z-serif);
  font-size: 17px;
  font-weight: 700;
  line-height: 1.15;
  transform: rotate(-3deg);
  box-shadow: 3px 3px 0 rgba(27, 42, 36, 0.16);
}
.brand {
  margin: 0 0 8px;
  font-family: var(--z-serif);
  font-size: 40px;
  font-weight: 700;
  letter-spacing: 0.14em;
  line-height: 1.1;
  color: var(--z-ink);
}
.tagline { margin: 0; font-size: 14px; letter-spacing: 0.06em; color: var(--z-ink-60); }

.form-card {
  overflow: hidden;
  border: 1px solid var(--z-line);
  border-radius: 12px;
  background: var(--z-card);
}
.form-card :deep(.van-cell-group--inset) { margin: 0; background: transparent; }
.form-card :deep(.van-cell) {
  background: transparent;
  padding: 12px 14px;
  font-size: 14px;
}
.form-card :deep(.van-cell::after) { border-bottom-color: var(--z-line); left: 14px; right: 14px; }
.form-card :deep(.van-cell:last-child::after) { display: none; }
.form-card :deep(.van-field__label) { width: 62px; color: var(--z-ink-60); font-size: 13px; }
.form-card :deep(.van-field__control) { color: var(--z-ink); }
.form-card :deep(.van-field__control::placeholder) { color: var(--z-ink-45); }
.form-card :deep(.van-button--plain) { border-radius: 6px; padding: 0 9px; }

.agree { margin: 14px 4px 18px; }
.agree-text { font-size: 12px; color: var(--z-ink-45); }

.submit-wrap { padding: 0 2px; }
.login-btn {
  height: 44px;
  border-radius: 8px;
  font-family: var(--z-serif);
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.1em;
}
</style>
