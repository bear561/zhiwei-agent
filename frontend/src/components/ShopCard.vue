<template>
  <div class="card shop-card" @click="$router.push(`/shop/${shop.id}`)">
    <van-image :src="firstImg" fit="cover" width="90" height="90" radius="6" />
    <div class="shop-info">
      <div class="shop-name">{{ shop.name }}</div>
      <div class="row">
        <van-rate :model-value="(shop.score || 0) / 10" readonly allow-half size="12" color="#ff6633" void-icon="star" void-color="#eee" />
        <span class="muted">{{ shop.comments }}条</span>
      </div>
      <div class="row">
        <span class="price">¥{{ shop.avgPrice }}/人</span>
        <van-tag v-if="shop.distance != null" plain type="primary">{{ formatDistance(shop.distance) }}</van-tag>
      </div>
      <div class="muted addr">{{ shop.address }}</div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
const props = defineProps({ shop: { type: Object, required: true } })
const firstImg = computed(() => (props.shop.images || '').split(',')[0])
const formatDistance = d => (d >= 1000 ? (d / 1000).toFixed(1) + 'km' : Math.round(d) + 'm')
</script>

<style scoped>
.shop-card { display: flex; gap: 10px; cursor: pointer; }
.shop-info { flex: 1; min-width: 0; }
.shop-name { font-size: 15px; font-weight: 600; margin-bottom: 4px; }
.row { display: flex; align-items: center; gap: 8px; margin: 3px 0; }
.addr { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
