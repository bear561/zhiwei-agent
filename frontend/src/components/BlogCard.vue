<template>
  <div class="card blog-card" @click="$router.push(`/blog/${blog.id}`)">
    <van-image v-if="firstImg" :src="firstImg" fit="cover" class="blog-img" radius="6" />
    <div class="blog-title">{{ blog.title }}</div>
    <div class="blog-meta">
      <span class="author">
        <van-image round width="20" height="20" :src="blog.icon || '/imgs/icons/default-icon.png'" />
        <span class="muted">{{ blog.name }}</span>
      </span>
      <span class="like" :class="{ liked: blog.isLike }" @click.stop="$emit('like', blog)">
        <van-icon :name="blog.isLike ? 'like' : 'like-o'" /> {{ blog.liked }}
      </span>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
const props = defineProps({ blog: { type: Object, required: true } })
defineEmits(['like'])
const firstImg = computed(() => (props.blog.images || '').split(',')[0])
</script>

<style scoped>
.blog-card { cursor: pointer; }
.blog-img { width: 100%; height: 160px; display: block; }
.blog-title { font-size: 14px; margin: 8px 0; line-height: 1.4; }
.blog-meta { display: flex; justify-content: space-between; align-items: center; }
.author { display: flex; align-items: center; gap: 6px; }
.like { color: #999; font-size: 12px; }
.like.liked { color: #ff6633; }
</style>
