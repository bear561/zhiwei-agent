<template>
  <div>
    <van-nav-bar title="商户列表" left-arrow @click-left="$router.back()" />
    <van-dropdown-menu active-color="#ff6633">
      <van-dropdown-item v-model="typeId" :options="typeOptions" @change="reload" />
    </van-dropdown-menu>
    <van-list v-model:loading="loading" :finished="finished" finished-text="没有更多了" @load="loadShops">
      <ShopCard v-for="s in shops" :key="s.id" :shop="s" />
    </van-list>
    <van-empty v-if="finished && shops.length === 0" description="暂无商户" />
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { shopTypes, shopsByType, shopsByName } from '@/api/shop'
import ShopCard from '@/components/ShopCard.vue'

const route = useRoute()
// 老前端固定坐标（杭州），走 GEO 5km 查询
const X = 120.149993, Y = 30.334229
const typeId = ref(route.query.type ? Number(route.query.type) : 0)
const name = ref(route.query.name || '')
const typeOptions = ref([{ text: '全部分类', value: 0 }])
const shops = ref([])
const loading = ref(false)
const finished = ref(false)
let current = 1

onMounted(async () => {
  const r = await shopTypes()
  typeOptions.value.push(...(r.data || []).map(t => ({ text: t.name, value: t.id })))
})

function reload() {
  shops.value = []
  current = 1
  finished.value = false
  loading.value = true
  loadShops()
}

async function loadShops() {
  try {
    let r
    if (name.value) {
      r = await shopsByName(name.value, current)
    } else if (typeId.value) {
      r = await shopsByType(typeId.value, current, X, Y)
    } else {
      r = await shopsByType(1, current, X, Y)
    }
    const list = r.data || []
    shops.value.push(...list)
    current++
    if (list.length === 0) finished.value = true
  } catch (e) { finished.value = true } finally { loading.value = false }
}
</script>
