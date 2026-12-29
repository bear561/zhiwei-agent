<template>
  <div class="other-page">
    <van-nav-bar title="TA 的主页" left-arrow @click-left="$router.back()" />

    <div class="card user-card" v-if="user">
      <van-image round width="60" height="60" :src="user.icon || '/imgs/icons/default-icon.png'"
        class="avatar" />
      <div class="u-info">
        <div class="u-name">{{ user.nickName }}</div>
        <div class="u-meta" v-if="info">
          <span>{{ info.city || '未填写城市' }}</span>
          <span>{{ info.fans || 0 }} 粉丝</span>
          <span>{{ info.followee || 0 }} 关注</span>
        </div>
      </div>
      <van-button v-if="!isSelf" size="small" :type="followed ? 'default' : 'primary'" class="follow-btn"
        @click="onFollow">
        {{ followed ? '已关注' : '关注' }}
      </van-button>
    </div>

    <div class="card common-card" v-if="common.length">
      <div class="common-label">共同关注</div>
      <div class="common">
        <span v-for="u in common" :key="u.id" class="common-item">
          <van-image round width="22" height="22" :src="u.icon || '/imgs/icons/default-icon.png'" />
          {{ u.nickName }}
        </span>
      </div>
    </div>

    <div class="sec-title">TA 的食帖</div>
    <van-list v-model:loading="loading" :finished="finished" :finished-text="loadError ? '' : '没有更多了'"
      @load="loadBlogs">
      <BlogCard v-for="b in blogs" :key="b.id" :blog="b" @like="onLike" />
    </van-list>
    <van-empty v-if="loadError" description="加载失败，点击重试" class="load-error" @click="retryBlogs" />
    <van-empty v-else-if="finished && blogs.length === 0" description="TA 还没发过食帖" />
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { showFailToast } from 'vant'
import { userById, userInfo } from '@/api/user'
import { userBlogs, likeBlog } from '@/api/blog'
import { follow, isFollow, commonFollow } from '@/api/follow'
import { useUserStore } from '@/stores/user'
import BlogCard from '@/components/BlogCard.vue'

const route = useRoute()
const store = useUserStore()
// 后端 Long id 以字符串下发，保持字符串（不转 Number，避免大 id 精度丢失）
const id = String(route.params.id)
const user = ref(null)
const info = ref(null)
const followed = ref(false)
const common = ref([])
const blogs = ref([])
const loading = ref(false)
const finished = ref(false)
const loadError = ref(false)
let current = 1
const isSelf = computed(() => String(store.profile?.id) === id)

onMounted(async () => {
  await store.loadProfile().catch(() => {})
  user.value = (await userById(id)).data
  info.value = (await userInfo(id)).data
  if (!isSelf.value) {
    followed.value = (await isFollow(id)).data
    common.value = (await commonFollow(id)).data || []
  }
})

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
    const list = (await userBlogs(id, current)).data || []
    blogs.value.push(...list)
    current++
    if (list.length === 0) finished.value = true
  } catch (e) {
    loadError.value = true
    finished.value = true
  } finally { loading.value = false }
}

async function onFollow() {
  try {
    await follow(id, !followed.value)
    followed.value = !followed.value
  } catch (e) { showFailToast(e.message) }
}

async function onLike(blog) {
  try {
    await likeBlog(blog.id)
    blog.isLike = !blog.isLike
    blog.liked += blog.isLike ? 1 : -1
  } catch (e) { showFailToast(e.message) }
}
</script>

<style scoped>
.other-page { padding-bottom: 12px; }

.user-card { display: flex; align-items: center; gap: 12px; padding: 14px; }
.avatar { flex-shrink: 0; background: var(--z-paper); border: 1px solid var(--z-line-soft); }
.u-info { flex: 1; min-width: 0; }
.u-name {
  font-family: var(--z-serif);
  font-size: 20px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--z-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.u-meta { display: flex; flex-wrap: wrap; gap: 4px 10px; margin-top: 5px; font-size: 12px; color: var(--z-ink-45); }
.follow-btn { flex-shrink: 0; border-radius: 6px; padding: 0 14px; }

.common-card { padding: 11px 14px; }
.common-label { font-size: 12px; color: var(--z-ink-45); }
.common { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 8px; }
.common-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 8px 3px 4px;
  border: 1px solid var(--z-line);
  border-radius: 6px;
  background: #fff;
  font-size: 12px;
  color: var(--z-ink-60);
}
.load-error { cursor: pointer; }
</style>
