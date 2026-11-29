<template>
  <div v-if="shop">
    <van-nav-bar :title="shop.name" left-arrow @click-left="$router.back()" />
    <van-swipe :autoplay="4000" indicator-color="#ff6633" class="swipe">
      <van-swipe-item v-for="(img, i) in imgs" :key="i">
        <van-image :src="img" fit="cover" width="100%" height="220" />
      </van-swipe-item>
    </van-swipe>

    <div class="card">
      <div class="shop-name">{{ shop.name }}</div>
      <div class="row">
        <van-rate :model-value="(shop.score || 0) / 10" readonly allow-half size="14" color="#ff6633" />
        <span class="muted">{{ shop.comments }}条评价</span>
        <span class="price">¥{{ shop.avgPrice }}/人</span>
      </div>
      <van-cell :title="shop.address" icon="location-o" :border="false" />
      <van-cell :title="`营业时间 ${shop.openHours || '暂无'}`" icon="clock-o" :border="false" />
    </div>

    <div class="feed-title">优惠券</div>
    <div v-for="v in vouchers" :key="v.id" class="card voucher">
      <div class="v-main">
        <div class="price big">¥{{ formatPrice(v.payValue) }}</div>
        <div class="muted">抵扣 ¥{{ formatPrice(v.actualValue) }}</div>
        <div class="v-title">{{ v.title }}</div>
        <div class="muted">{{ v.subTitle }}</div>
        <div v-if="v.type === 1" class="muted">
          {{ formatTime(v.beginTime) }} ~ {{ formatTime(v.endTime) }} · 库存 {{ v.stock }}
        </div>
      </div>
      <div class="v-action">
        <van-button v-if="v.type === 1" size="small" type="primary" round
          :disabled="seckillState(v).disabled" :loading="seckillLoading === v.id"
          @click="onSeckill(v)">
          {{ seckillState(v).text }}
        </van-button>
        <van-button v-else size="small" plain round disabled>普通券</van-button>
      </div>
    </div>
    <van-empty v-if="vouchers.length === 0" description="暂无优惠券" />
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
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
    showSuccessToast(`抢购成功！订单号 ${r.data}`)
    v.stock--
  } catch (e) { showFailToast(e.message) } finally { seckillLoading.value = null }
}
</script>

<style scoped>
.swipe { margin-bottom: 4px; }
.shop-name { font-size: 17px; font-weight: 600; }
.row { display: flex; align-items: center; gap: 8px; margin: 6px 0; }
.feed-title { font-size: 15px; font-weight: 600; margin: 10px 12px 4px; }
.voucher { display: flex; justify-content: space-between; align-items: center; }
.price.big { font-size: 20px; }
.v-title { font-size: 14px; margin: 4px 0; }
</style>
