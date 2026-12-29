<template>
  <article class="card blog-card" role="link" tabindex="0" @click="$router.push(`/blog/${blog.id}`)"
    @keydown.enter.self="$router.push(`/blog/${blog.id}`)">
    <van-image v-if="firstImg" :src="firstImg" fit="cover" class="blog-img" radius="7" lazy-load />
    <h3 class="blog-title">{{ blog.title }}</h3>
    <div class="blog-meta">
      <span class="author">
        <van-image round width="20" height="20" :src="blog.icon || '/imgs/icons/default-icon.png'" />
        <span class="author-name">{{ blog.name }}</span>
      </span>
      <span class="like" :class="{ liked: blog.isLike }" @click.stop="$emit('like', blog)">
        <van-icon :name="blog.isLike ? 'like' : 'like-o'" /> {{ blog.liked }}
      </span>
    </div>
  </article>
</template>

<script setup>
import { computed } from 'vue'
const props = defineProps({ blog: { type: Object, required: true } })
defineEmits(['like'])
const firstImg = computed(() => (props.blog.images || '').split(',')[0])
</script>

<style scoped>
.blog-card { cursor: pointer; padding: 10px 10px 12px; }
.blog-img { width: 100%; height: 168px; display: block; background: var(--z-paper); }
.blog-title {
  margin: 10px 2px 8px;
  font-family: var(--z-serif);
  font-size: 16.5px;
  font-weight: 700;
  line-height: 1.45;
  letter-spacing: 0.02em;
  color: var(--z-ink);
}
.blog-meta { display: flex; justify-content: space-between; align-items: center; padding: 0 2px; }
.author { display: flex; align-items: center; gap: 6px; min-width: 0; }
.author-name { font-size: 12px; color: var(--z-ink-45); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.like { display: inline-flex; align-items: center; gap: 3px; color: var(--z-ink-45); font-size: 12px; }
.like.liked { color: var(--z-red); }
</style>
