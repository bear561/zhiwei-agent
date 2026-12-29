<template>
  <div class="home-page">
    <header class="home-head">
      <div class="head-row">
        <div class="brand">
          <span class="brand-seal" aria-hidden="true"><span>知</span><span>味</span></span>
          <div class="brand-text">
            <span class="brand-name">知味</span>
            <span class="brand-sub">发现街巷里的好味道</span>
          </div>
        </div>
        <van-icon name="user-o" size="22" class="me-icon" @click="$router.push('/me')" />
      </div>
      <van-search v-model="kw" placeholder="搜店名、想吃的那一口" shape="round" background="transparent"
        class="search" @search="onSearch" />
    </header>

    <div class="sec-title">找点吃的</div>
    <button v-if="typesError" type="button" class="type-error" @click="loadTypes">分类加载失败，点击重试</button>
    <div v-else class="type-grid">
      <button v-for="t in types" :key="t.id" type="button" class="type-tile"
        @click="$router.push(`/shop/list?type=${t.id}`)">
        <van-image :src="'/imgs' + t.icon" width="30" height="30" class="type-icon" />
        <span class="type-name">{{ t.name }}</span>
      </button>
    </div>

    <div class="sec-title">大家最近在吃<span class="sec-hint">按热度</span></div>
    <van-list v-model:loading="loading" :finished="finished" :finished-text="loadError ? '' : '没有更多了'"
      @load="loadBlogs">
      <BlogCard v-for="b in blogs" :key="b.id" :blog="b" @like="onLike" />
    </van-list>
    <van-empty v-if="loadError" description="加载失败，点击重试" class="load-error" @click="retryBlogs" />
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast } from 'vant'
import { shopTypes } from '@/api/shop'
import { hotBlogs, likeBlog } from '@/api/blog'
import BlogCard from '@/components/BlogCard.vue'

defineOptions({ name: 'IndexView' })

const router = useRouter()
const kw = ref('')
const types = ref([])
const typesError = ref(false)
const blogs = ref([])
const loading = ref(false)
const finished = ref(false)
const loadError = ref(false)
let current = 1

async function loadTypes() {
  typesError.value = false
  try {
    types.value = (await shopTypes()).data || []
  } catch (e) {
    typesError.value = true
  }
}

onMounted(loadTypes)

function retryBlogs() {
  blogs.value = []
  current = 1
  finished.value = false
  loadError.value = false
  loading.value = true
  loadBlogs()
}

async function loadBlogs() {
  try {
    const r = await hotBlogs(current)
    const list = r.data || []
    blogs.value.push(...list)
    current++
    if (list.length === 0) finished.value = true
  } catch (e) {
    loadError.value = true
    finished.value = true
  } finally { loading.value = false }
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
.home-page { padding-top: 6px; }

.home-head { padding: 10px 14px 6px; }
.head-row { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.brand { display: flex; align-items: center; gap: 10px; }
.brand-seal {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 35px;
  border-radius: 4px;
  background: var(--z-red);
  color: #fdf7ef;
  font-family: var(--z-serif);
  font-size: 11.5px;
  font-weight: 700;
  line-height: 1.12;
  transform: rotate(-3deg);
  box-shadow: 2px 2px 0 rgba(27, 42, 36, 0.14);
}
.brand-text { display: flex; flex-direction: column; gap: 1px; }
.brand-name { font-family: var(--z-serif); font-size: 21px; font-weight: 700; letter-spacing: 0.08em; line-height: 1.1; color: var(--z-ink); }
.brand-sub { font-size: 11px; color: var(--z-ink-45); letter-spacing: 0.02em; }
.me-icon { color: var(--z-ink); padding: 4px; cursor: pointer; }

.search { padding: 0; }
.search :deep(.van-search__content) {
  background: var(--z-card);
  border: 1px solid var(--z-line);
  border-radius: 10px;
  padding-left: 10px;
}
.search :deep(.van-field__control) { color: var(--z-ink); font-size: 14px; }
.search :deep(.van-field__control::placeholder) { color: var(--z-ink-45); }
.search :deep(.van-icon-search) { color: var(--z-ink-45); }

.type-grid { display: grid; grid-template-columns: repeat(5, 1fr); gap: 8px; padding: 0 14px; }
.type-error {
  display: block;
  width: calc(100% - 28px);
  margin: 0 14px;
  padding: 12px;
  border: 1px dashed var(--z-line);
  border-radius: 8px;
  background: var(--z-card);
  color: var(--z-ink-60);
  font-family: inherit;
  font-size: 12.5px;
  cursor: pointer;
}
.type-tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 10px 2px 8px;
  border: 1px solid var(--z-line);
  border-radius: 8px;
  background: var(--z-card);
  font-family: inherit;
  color: var(--z-ink);
  cursor: pointer;
}
.type-tile:active { background: #f1e7e0; }
.type-icon { background: transparent; }
.type-name { font-size: 11.5px; line-height: 1.2; letter-spacing: 0.01em; }
.load-error { cursor: pointer; }
</style>
