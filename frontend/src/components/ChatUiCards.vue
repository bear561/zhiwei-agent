<template>
  <div v-if="ui && (ui.shops?.length || ui.orders?.length)" class="ui-cards">
    <div v-if="ui.shops?.length" class="ui-section">
      <div class="ui-label">相关店铺</div>
      <div v-for="s in ui.shops" :key="s.id" class="shop-item" @click="goShop(s.id)">
        <van-image :src="s.image || '/imgs/icons/default-icon.png'" fit="cover" width="52" height="52"
          radius="6" class="shop-img" />
        <div class="shop-meta">
          <div class="shop-name">{{ s.name }}</div>
          <div class="shop-line">
            <span class="shop-score">★ {{ fmtScore(s.score) }}</span>
            <span>¥{{ s.avgPrice ?? '--' }}/人</span>
            <span v-if="s.distance != null" class="shop-dist">{{ fmtDistance(s.distance) }}</span>
          </div>
          <div class="shop-addr">{{ s.area }} · {{ s.address }}</div>
        </div>
        <van-icon name="arrow" color="#9aa59e" />
      </div>
    </div>

    <div v-if="ui.orders?.length" class="ui-section">
      <div class="ui-label">订单信息</div>
      <div v-for="o in ui.orders" :key="o.id" class="order-item">
        <div class="order-main">
          <div class="order-id">订单 #{{ o.id }}</div>
          <div class="order-sub">券 #{{ o.voucherId }} · {{ formatTime(o.createTime) }}</div>
        </div>
        <span class="status-chip" :class="statusClass(o.status)">{{ o.statusText }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'

defineProps({
  ui: { type: Object, default: null }
})

const router = useRouter()

const fmtScore = s => (s == null ? '--' : Number(s).toFixed(1))
const fmtDistance = d => (d >= 1000 ? (d / 1000).toFixed(1) + 'km' : Math.round(d) + 'm')
const formatTime = t => (t || '').replace('T', ' ').slice(0, 16)
const statusClass = s => (s === 2 || s === 3 ? 'done' : s === 1 || s === 5 ? 'wait' : 'off')

function goShop(id) {
  router.push(`/shop/${id}`)
}
</script>

<style scoped>
.ui-cards {
  --serif: "Songti SC", "STSong", "Noto Serif CJK SC", "Source Han Serif SC", "SimSun", serif;
  --sans: -apple-system, BlinkMacSystemFont, "PingFang SC", "HarmonyOS Sans SC", "Microsoft YaHei", "Helvetica Neue", sans-serif;
  --ink: #1b2a24;
  --card: #fbfcf8;
  --red: #c8442a;
  --jade: #2e6b58;
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-family: var(--sans);
  color: var(--ink);
}
.ui-section {
  padding: 10px 12px;
  background: var(--card);
  border: 1px solid rgba(27, 42, 36, 0.1);
  border-radius: 10px;
}
.ui-label {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 2px;
  font-family: var(--serif);
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.03em;
  color: var(--ink);
}
.ui-label::before { content: ""; width: 3px; height: 12px; border-radius: 1px; background: var(--red); }

.shop-item { display: flex; align-items: center; gap: 10px; padding: 9px 0; cursor: pointer; }
.shop-item + .shop-item { border-top: 1px dashed rgba(27, 42, 36, 0.14); }
.shop-img { flex-shrink: 0; background: #edf1ea; }
.shop-meta { flex: 1; min-width: 0; }
.shop-name {
  margin-bottom: 3px;
  font-size: 14.5px;
  font-weight: 600;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.shop-line { display: flex; align-items: center; gap: 8px; margin-bottom: 2px; font-size: 12px; color: rgba(27, 42, 36, 0.68); }
.shop-score { color: var(--red); font-weight: 600; }
.shop-dist { color: var(--jade); }
.shop-addr { font-size: 12px; color: rgba(27, 42, 36, 0.46); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

.order-item { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 9px 0; }
.order-item + .order-item { border-top: 1px dashed rgba(27, 42, 36, 0.14); }
.order-main { min-width: 0; }
.order-id { font-family: var(--serif); font-size: 15px; font-weight: 700; color: var(--ink); }
.order-sub { margin-top: 2px; font-size: 12px; color: rgba(27, 42, 36, 0.5); }

.status-chip {
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}
.status-chip.done { background: #dbe8e1; color: #235849; }
.status-chip.wait { background: #f3e6c8; color: #7c5711; }
.status-chip.off { background: #e3e6e1; color: #58645d; }
</style>
