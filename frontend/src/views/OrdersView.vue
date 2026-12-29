<template>
  <div class="orders-page page">
    <van-nav-bar title="我的订单" left-arrow @click-left="$router.back()" />

    <van-tabs v-model:active="tab" sticky class="order-tabs" color="#c8442a"
      title-active-color="#1b2a24" title-inactive-color="rgba(27, 42, 36, 0.46)">
      <van-tab v-for="t in TABS" :key="t.status" :title="t.label" :name="t.status" />
    </van-tabs>

    <div class="list">
      <van-pull-refresh v-model="refreshing" @refresh="load">
        <div v-if="loading && !orders.length" class="loading"><van-loading size="20" /></div>
        <template v-for="o in orders" :key="o.id">
          <div class="card order-card">
            <div class="order-head">
              <span class="order-no">订单 {{ o.id }}</span>
              <span class="order-status" :class="statusOf(o).tone">{{ statusOf(o).text }}</span>
            </div>
            <div class="order-body">
              <div class="voucher-title">{{ o.voucherTitle || `优惠券 #${o.voucherId}` }}</div>
              <div class="order-meta">
                <span>下单 {{ formatTime(o.createTime) }}</span>
                <span v-if="o.payTime">支付 {{ formatTime(o.payTime) }}</span>
              </div>
              <div v-if="o.status === 1" class="order-hint">请在 {{ formatTime(o.payDeadline) }} 前支付，超时订单将自动取消</div>
            </div>
            <div class="order-foot">
              <span class="price">¥{{ formatPrice(o.payValue) }}</span>
              <span v-if="o.actualValue" class="actual">抵扣 ¥{{ formatPrice(o.actualValue) }}</span>
              <van-button v-if="o.status === 1" size="small" type="primary" class="pay-btn" :loading="paying === o.id"
                @click="onPay(o)">去支付</van-button>
            </div>
          </div>
        </template>
        <van-empty v-if="!loading && !orders.length"
          :description="expecting ? '订单处理中，请稍候…' : tab === 0 ? '还没有订单，去抢一张券吧' : '暂无相关订单'" />
      </van-pull-refresh>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
import { myOrders as myOrdersApi, payOrder as payOrderApi } from '@/api/voucher'
import { formatPrice, formatTime } from '@/utils/format'

const TABS = [
  { status: 0, label: '全部' },
  { status: 1, label: '待支付' },
  { status: 2, label: '已支付' },
  { status: 4, label: '已取消' }
]
const STATUS_TEXT = { 1: '待支付', 2: '已支付', 3: '已核销', 4: '已取消', 5: '退款中', 6: '已退款' }
const STATUS_TONE = { 1: 'warn', 2: 'ok', 3: 'ok', 4: 'muted', 5: 'warn', 6: 'muted' }

const route = useRoute()
const router = useRouter()
const tab = ref(0)
const orders = ref([])
const loading = ref(false)
const refreshing = ref(false)
const paying = ref(null)
let timer = null

// 刚下单时订单还在异步落库：带 ?expect=<orderId> 进入时短轮询，直到该订单出现
const expecting = ref(String(route.query.expect || ''))
const statusOf = o => ({
  text: STATUS_TEXT[o.status] || `状态${o.status}`,
  tone: STATUS_TONE[o.status] || 'muted'
})
const hasPending = computed(() => orders.value.some(o => o.status === 1))

async function load() {
  loading.value = !refreshing.value && orders.value.length === 0
  try {
    const r = await myOrdersApi(tab.value || undefined)
    orders.value = r.data || []
  } catch (e) {
    showFailToast(e.message)
  } finally {
    loading.value = false
    refreshing.value = false
  }
}

async function onPay(o) {
  paying.value = o.id
  try {
    await payOrderApi(o.id)
    showSuccessToast('支付成功')
    await load()
  } catch (e) {
    showFailToast(e.message)
    await load()
  } finally {
    paying.value = null
  }
}

watch(tab, () => { expecting.value = ''; load() })
onMounted(async () => {
  await load()
  if (expecting.value && !orders.value.some(o => String(o.id) === expecting.value)) {
    router.replace({ path: '/orders' })
    for (let i = 0; i < 8 && !orders.value.some(o => String(o.id) === expecting.value); i++) {
      await new Promise(r => setTimeout(r, 600))
      await load()
    }
    expecting.value = ''
  }
  // 待支付订单的支付截止时间会到期：有未支付订单时每 30 秒刷新一次（超时关单后状态同步为已取消）
  timer = setInterval(() => { if (hasPending.value) load() }, 30_000)
})
onBeforeUnmount(() => clearInterval(timer))
</script>

<style scoped>
.orders-page { min-height: calc(100vh - 50px); }
.order-tabs { margin-bottom: 10px; }
.list { padding: 0 12px 16px; }
.loading { display: grid; place-items: center; padding: 40px 0; }

.order-card { margin-bottom: 10px; padding: 12px 14px; }
.order-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 6px; }
.order-no { font-size: 12px; color: var(--z-ink-45); font-variant-numeric: tabular-nums; }
.order-status { font-family: var(--z-serif); font-size: 13px; font-weight: 700; letter-spacing: 0.02em; }
.order-status.ok { color: var(--z-jade); }
.order-status.warn { color: var(--z-mustard); }
.order-status.muted { color: var(--z-ink-45); }

.voucher-title { font-family: var(--z-serif); font-size: 16.5px; font-weight: 700; letter-spacing: 0.02em; color: var(--z-ink); }
.order-meta { display: flex; flex-wrap: wrap; gap: 4px 12px; margin-top: 4px; font-size: 12px; color: var(--z-ink-45); }
.order-hint { margin-top: 6px; font-size: 12px; color: var(--z-mustard); }

.order-foot {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--z-line);
}
.price { font-family: var(--z-serif); font-size: 18px; font-weight: 700; color: var(--z-red); }
.actual { flex: 1; font-size: 12px; color: var(--z-ink-45); text-decoration: line-through; }
.pay-btn { background: var(--z-red); border-color: var(--z-red); border-radius: 6px; }
</style>
