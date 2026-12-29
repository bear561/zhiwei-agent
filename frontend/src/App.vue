<template>
  <div class="page">
    <!-- 首页/商户列表保留组件状态，从详情返回不重新拉第一页 -->
    <router-view v-slot="{ Component }">
      <keep-alive :include="['IndexView', 'ShopListView']">
        <component :is="Component" />
      </keep-alive>
    </router-view>
    <FootBar v-if="route.meta.tab" />
  </div>
</template>

<script setup>
import { useRoute } from 'vue-router'
import FootBar from '@/components/FootBar.vue'
const route = useRoute()
</script>
