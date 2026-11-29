<template>
  <div class="page">
    <router-view />
    <FootBar v-if="route.meta.tab" />
  </div>
</template>

<script setup>
import { useRoute } from 'vue-router'
import FootBar from '@/components/FootBar.vue'
const route = useRoute()
</script>
