<template>
  <div class="card shop-card" role="link" tabindex="0" @click="$router.push(`/shop/${shop.id}`)"
    @keydown.enter.self="$router.push(`/shop/${shop.id}`)">
    <van-image :src="firstImg" fit="cover" width="88" height="88" radius="7" class="shop-thumb" lazy-load />
    <div class="shop-info">
      <div class="shop-name">{{ shop.name }}</div>
      <div class="row">
        <van-rate :model-value="(shop.score || 0) / 10" readonly allow-half size="12" color="#c8442a"
          void-icon="star" void-color="#dfe5dd" />
        <span class="muted">{{ shop.comments }}条</span>
      </div>
      <div class="row">
        <span class="price">¥{{ shop.avgPrice }}/人</span>
        <span v-if="shop.distance != null" class="dist">{{ formatDistance(shop.distance) }}</span>
      </div>
      <div class="muted addr">{{ shop.area }} · {{ shop.address }}</div>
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
.shop-card { display: flex; gap: 12px; cursor: pointer; padding: 12px; }
.shop-thumb { flex-shrink: 0; background: var(--z-paper); }
.shop-info { flex: 1; min-width: 0; }
.shop-name {
  margin-bottom: 4px;
  font-family: var(--z-serif);
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--z-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.row { display: flex; align-items: center; gap: 8px; margin: 3px 0; }
.dist { padding: 1px 6px; border-radius: 4px; background: #dbe8e1; color: #235849; font-size: 11px; }
.addr { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
