<template>
  <div class="shop-list-page">
    <van-nav-bar title="附近好店" left-arrow @click-left="$router.back()" />

    <div v-if="name" class="search-note">搜索「{{ name }}」的结果</div>
    <div v-if="!name" class="filter-row" role="tablist" aria-label="商户分类">
      <button v-for="opt in typeOptions" :key="opt.value" type="button" class="filter-chip"
        :class="{ active: typeId === opt.value }" @click="selectType(opt.value)">{{ opt.text }}</button>
    </div>

    <van-list v-model:loading="loading" :finished="finished" :finished-text="loadError ? '' : '没有更多了'"
      @load="loadShops">
      <ShopCard v-for="s in shops" :key="s.id" :shop="s" />
    </van-list>
    <van-empty v-if="loadError" description="加载失败，点击重试" class="load-error" @click="reload" />
    <van-empty v-else-if="finished && shops.length === 0" description="这一带还没收录商户，换个分类看看" />
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { shopTypes, shopsByType, shopsByName } from '@/api/shop'
import ShopCard from '@/components/ShopCard.vue'

defineOptions({ name: 'ShopListView' })

const route = useRoute()
// 老前端固定坐标（杭州），走 GEO 5km 查询
const X = 120.149993, Y = 30.334229
// 后端 Long id 以字符串下发（避免 JS 精度丢失），这里保持字符串，不转 Number
const typeId = ref(route.query.type ? String(route.query.type) : '1')
const name = ref(route.query.name || '')
const typeOptions = ref([])
const shops = ref([])
const loading = ref(false)
const finished = ref(false)
const loadError = ref(false)
let current = 1
let seq = 0

onMounted(async () => {
  const r = await shopTypes()
  typeOptions.value.push(...(r.data || []).map(t => ({ text: t.name, value: String(t.id) })))
})

function selectType(value) {
  if (typeId.value === value) return
  typeId.value = value
  reload()
}

function reload() {
  // 自增序号：上一分类/上一轮仍在途的响应回来时会因 seq 不匹配被丢弃
  seq++
  shops.value = []
  current = 1
  finished.value = false
  loadError.value = false
  loading.value = true
  loadShops()
}

async function loadShops() {
  const mySeq = ++seq
  const page = current
  try {
    let r
    if (name.value) {
      r = await shopsByName(name.value, page)
    } else {
      r = await shopsByType(typeId.value, page, X, Y)
    }
    if (mySeq !== seq) return
    const list = r.data || []
    shops.value.push(...list)
    current = page + 1
    if (list.length === 0) finished.value = true
  } catch (e) {
    if (mySeq !== seq) return
    loadError.value = true
    finished.value = true
  } finally {
    if (mySeq === seq) loading.value = false
  }
}
</script>

<style scoped>
.shop-list-page { padding-bottom: 12px; }

.search-note { margin: 12px 14px 0; font-size: 12px; color: var(--z-ink-60); }

.filter-row {
  display: flex;
  gap: 8px;
  padding: 12px 14px 6px;
  overflow-x: auto;
  scrollbar-width: none;
}
.filter-row::-webkit-scrollbar { display: none; }
.filter-chip {
  flex-shrink: 0;
  padding: 6px 12px;
  border: 1px solid var(--z-line);
  border-radius: 6px;
  background: var(--z-card);
  color: var(--z-ink);
  font-family: inherit;
  font-size: 13px;
  line-height: 1.3;
  cursor: pointer;
}
.filter-chip.active {
  background: var(--z-ink);
  border-color: var(--z-ink);
  color: #f7f5ee;
}
.load-error { cursor: pointer; }
</style>
