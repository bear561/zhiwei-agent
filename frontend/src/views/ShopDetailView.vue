<template>
  <div v-if="shop" class="shop-detail">
    <van-nav-bar :title="shop.name" left-arrow @click-left="$router.back()" />

    <div class="hero">
      <van-swipe :autoplay="4000" indicator-color="#c8442a" class="swipe">
        <van-swipe-item v-for="(img, i) in imgs" :key="i">
          <van-image :src="img" fit="cover" width="100%" height="220" />
        </van-swipe-item>
      </van-swipe>
    </div>

    <section class="card info-card">
      <h1 class="shop-name">{{ shop.name }}</h1>
      <div class="row">
        <van-rate :model-value="(shop.score || 0) / 10" readonly allow-half size="14" color="#c8442a"
          void-icon="star" void-color="#dfe5dd" />
        <span class="muted">{{ shop.comments }}条评价</span>
        <span class="price">¥{{ shop.avgPrice }}/人</span>
      </div>
      <div class="info-line"><van-icon name="location-o" /><span>{{ shop.address }}</span></div>
      <div class="info-line"><van-icon name="clock-o" /><span>营业时间 {{ shop.openHours || '暂无' }}</span></div>
    </section>

    <div class="sec-title">到店优惠</div>
    <div v-for="v in vouchers" :key="v.id" class="voucher-ticket">
      <div class="v-price">
        <div class="v-amount"><span class="v-yen">¥</span>{{ formatPrice(v.payValue) }}</div>
        <div class="v-actual">抵 ¥{{ formatPrice(v.actualValue) }}</div>
      </div>
      <div class="v-body">
        <div class="v-title">{{ v.title }}</div>
        <div class="v-sub">{{ v.subTitle }}</div>
        <div v-if="v.type === 1" class="v-meta">
          {{ formatTime(v.beginTime) }} ~ {{ formatTime(v.endTime) }} · 库存 {{ v.stock }}
        </div>
      </div>
      <div class="v-action">
        <van-button v-if="v.type === 1" size="small" type="primary" class="seckill-btn"
          :disabled="seckillState(v).disabled" :loading="seckillLoading === v.id" @click="onSeckill(v)">
          {{ seckillState(v).text }}
        </van-button>
        <span v-else class="normal-tag">普通券</span>
      </div>
    </div>
    <van-empty v-if="vouchers.length === 0" description="这家店暂时没有可领的券" />
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showDialog, showFailToast } from 'vant'
import { shopById } from '@/api/shop'
import { shopVouchers, seckill } from '@/api/voucher'
import { formatPrice, formatTime } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const shop = ref(null)
const vouchers = ref([])
const seckillLoading = ref(null)
const imgs = computed(() => (shop.value?.images || '').split(',').filter(Boolean))

onMounted(async () => {
  const id = route.params.id
  shop.value = (await shopById(id)).data
  vouchers.value = (await shopVouchers(id)).data || []
})

function seckillState(v) {
  const now = Date.now()
  if (v.beginTime && new Date(v.beginTime).getTime() > now) return { disabled: true, text: '未开始' }
  if (v.endTime && new Date(v.endTime).getTime() < now) return { disabled: true, text: '已结束' }
  if (v.stock != null && v.stock <= 0) return { disabled: true, text: '已抢光' }
  return { disabled: false, text: '抢购' }
}

async function onSeckill(v) {
  if (!sessionStorage.getItem('token')) return router.push('/login')
  seckillLoading.value = v.id
  try {
    const r = await seckill(v.id)
    v.stock--
    showDialog({
      title: '抢购成功',
      message: `订单号 ${r.data}\n请在 10 分钟内完成支付，超时订单将自动取消`,
      confirmButtonText: '去支付',
      cancelButtonText: '稍后再说'
    }).then(() => router.push({ path: '/orders', query: { expect: String(r.data) } })).catch(() => {})
  } catch (e) { showFailToast(e.message) } finally { seckillLoading.value = null }
}
</script>

<style scoped>
.shop-detail { padding-bottom: 16px; }

.hero { padding: 10px 12px 0; }
.swipe { overflow: hidden; border-radius: 10px; border: 1px solid var(--z-line); background: var(--z-card); }

.info-card { margin-top: 10px; }
.shop-name {
  margin: 0 0 8px;
  font-family: var(--z-serif);
  font-size: 21px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.35;
  color: var(--z-ink);
}
.row { display: flex; align-items: center; gap: 8px; margin: 4px 0 10px; flex-wrap: wrap; }
.info-line {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  padding: 6px 0;
  font-size: 13px;
  line-height: 1.5;
  color: var(--z-ink-60);
}
.info-line + .info-line { border-top: 1px dashed var(--z-line); }
.info-line .van-icon { margin-top: 2px; color: var(--z-jade); font-size: 15px; }

/* 优惠券票根：左侧价格区 + 虚线齿孔 + 右侧说明 */
.voucher-ticket {
  display: flex;
  align-items: stretch;
  margin: 10px 12px;
  background: var(--z-card);
  border: 1px solid var(--z-line);
  border-radius: 10px;
  overflow: hidden;
}
.v-price {
  flex-shrink: 0;
  width: 88px;
  padding: 12px 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: #f6ebe4;
  border-right: 1px dashed rgba(200, 68, 42, 0.45);
  text-align: center;
}
.v-amount {
  font-family: var(--z-serif);
  font-size: 22px;
  font-weight: 700;
  line-height: 1.1;
  color: var(--z-red);
}
.v-yen { font-size: 13px; margin-right: 1px; }
.v-actual { margin-top: 5px; font-size: 11px; color: #9a6a53; }
.v-body { flex: 1; min-width: 0; padding: 11px 10px; }
.v-title {
  font-family: var(--z-serif);
  font-size: 15.5px;
  font-weight: 700;
  letter-spacing: 0.01em;
  color: var(--z-ink);
  line-height: 1.35;
}
.v-sub { margin-top: 3px; font-size: 12px; color: var(--z-ink-60); line-height: 1.45; }
.v-meta { margin-top: 4px; font-size: 11px; color: var(--z-ink-45); line-height: 1.4; }
.v-action { flex-shrink: 0; display: flex; align-items: center; padding-right: 10px; }
.seckill-btn { border-radius: 6px; font-size: 12px; padding: 0 11px; height: 30px; }
.normal-tag {
  display: inline-block;
  padding: 3px 7px;
  border: 1px solid var(--z-line);
  border-radius: 4px;
  font-size: 11px;
  color: var(--z-ink-45);
  white-space: nowrap;
}
</style>
