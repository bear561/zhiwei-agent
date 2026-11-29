<template>
  <div>
    <van-nav-bar title="TA 的主页" left-arrow @click-left="$router.back()" />
    <div class="card user-card" v-if="user">
      <van-image round width="60" height="60" :src="user.icon || '/imgs/icons/default-icon.png'" />
      <div class="u-info">
        <div class="u-name">{{ user.nickName }}</div>
        <div class="muted" v-if="info">{{ info.city || '' }} {{ info.fans || 0 }}粉丝 · {{ info.followee || 0 }}关注</div>
      </div>
      <van-button v-if="!isSelf" size="small" :type="followed ? 'default' : 'primary'" round @click="onFollow">
        {{ followed ? '已关注' : '关注' }}
      </van-button>
    </div>

    <div class="card" v-if="common.length">
      <div class="muted">共同关注</div>
      <div class="common">
        <span v-for="u in common" :key="u.id" class="common-item">
          <van-image round width="24" height="24" :src="u.icon || '/imgs/icons/default-icon.png'" />
          {{ u.nickName }}
        </span>
      </div>
    </div>

    <van-list v-model:loading="loading" :finished="finished" finished-text="没有更多了" @load="loadBlogs">
      <BlogCard v-for="b in blogs" :key="b.id" :blog="b" @like="onLike" />
    </van-list>
    <van-empty v-if="finished && blogs.length === 0" description="TA 还没有发笔记" />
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
const id = Number(route.params.id)
const user = ref(null)
const info = ref(null)
const followed = ref(false)
const common = ref([])
const blogs = ref([])
const loading = ref(false)
const finished = ref(false)
let current = 1
const isSelf = computed(() => store.profile?.id === id)

onMounted(async () => {
  await store.loadProfile().catch(() => {})
  user.value = (await userById(id)).data
  info.value = (await userInfo(id)).data
  if (!isSelf.value) {
    followed.value = (await isFollow(id)).data
    common.value = (await commonFollow(id)).data || []
  }
})

async function loadBlogs() {
  try {
    const list = (await userBlogs(id, current)).data || []
    blogs.value.push(...list)
    current++
    if (list.length === 0) finished.value = true
  } catch (e) { finished.value = true } finally { loading.value = false }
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
.user-card { display: flex; align-items: center; gap: 12px; }
.u-info { flex: 1; }
.u-name { font-size: 16px; font-weight: 600; }
.common { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 6px; }
.common-item { display: flex; align-items: center; gap: 4px; font-size: 12px; }
</style>
