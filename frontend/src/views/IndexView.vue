<template>
  <div>
    <div class="search-bar">
      <van-button size="small" plain hairline>杭州</van-button>
      <van-search v-model="kw" placeholder="搜索商户" shape="round" @search="onSearch" />
      <van-icon name="user-o" size="22" @click="$router.push('/me')" />
    </div>

    <van-grid :column-num="5" :border="false" class="types">
      <van-grid-item v-for="t in types" :key="t.id" @click="$router.push(`/shop/list?type=${t.id}`)">
        <van-image :src="'/imgs' + t.icon" width="36" height="36" />
        <span class="type-name">{{ t.name }}</span>
      </van-grid-item>
    </van-grid>

    <div class="feed-title">热门探店笔记</div>
    <van-list v-model:loading="loading" :finished="finished" finished-text="没有更多了" @load="loadBlogs">
      <BlogCard v-for="b in blogs" :key="b.id" :blog="b" @like="onLike" />
    </van-list>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast } from 'vant'
import { shopTypes } from '@/api/shop'
import { hotBlogs, likeBlog } from '@/api/blog'
import BlogCard from '@/components/BlogCard.vue'

const router = useRouter()
const kw = ref('')
const types = ref([])
const blogs = ref([])
const loading = ref(false)
const finished = ref(false)
let current = 1

onMounted(async () => {
  try { types.value = (await shopTypes()).data || [] } catch (e) { showFailToast(e.message) }
})

async function loadBlogs() {
  try {
    const r = await hotBlogs(current)
    const list = r.data || []
    blogs.value.push(...list)
    current++
    if (list.length === 0) finished.value = true
  } catch (e) { finished.value = true } finally { loading.value = false }
}

async function onLike(blog) {
  if (!sessionStorage.getItem('token')) return router.push('/login')
  try {
    await likeBlog(blog.id)
    blog.isLike = !blog.isLike
    blog.liked += blog.isLike ? 1 : -1
  } catch (e) { showFailToast(e.message) }
}

function onSearch() {
  if (kw.value.trim()) router.push(`/shop/list?name=${encodeURIComponent(kw.value.trim())}`)
}
</script>

<style scoped>
.search-bar { display: flex; align-items: center; gap: 6px; padding: 6px 10px; background: #ff6633; }
.search-bar :deep(.van-search) { flex: 1; padding: 0; background: transparent; }
.search-bar :deep(.van-icon) { color: #fff; }
.types { margin: 8px 0; }
.type-name { font-size: 12px; margin-top: 4px; }
.feed-title { font-size: 15px; font-weight: 600; margin: 10px 12px 4px; }
</style>
