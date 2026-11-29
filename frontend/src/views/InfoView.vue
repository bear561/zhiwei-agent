<template>
  <div>
    <van-nav-bar title="我的" />
    <div class="card user-card" v-if="store.profile">
      <van-image round width="60" height="60" :src="store.profile.icon || '/imgs/icons/default-icon.png'" />
      <div class="u-info">
        <div class="u-name">{{ store.profile.nickName }}</div>
        <div class="muted" v-if="store.info">{{ store.info.city || '' }} {{ store.info.fans || 0 }}粉丝 · {{ store.info.followee || 0 }}关注</div>
      </div>
      <van-button size="small" plain round @click="$router.push('/me/edit')">编辑</van-button>
    </div>

    <div class="card sign-card">
      <span>连续签到 <b class="price">{{ signDays }}</b> 天</span>
      <van-button size="small" type="primary" round :disabled="signed" @click="onSign">
        {{ signed ? '已签到' : '签到' }}
      </van-button>
    </div>

    <van-tabs v-model:active="tab" sticky color="#ff6633">
      <van-tab title="我的笔记">
        <van-list v-model:loading="loadingMy" :finished="finishedMy" finished-text="没有更多了" @load="loadMy">
          <BlogCard v-for="b in myBlogs" :key="b.id" :blog="b" @like="onLike" />
        </van-list>
        <van-empty v-if="finishedMy && myBlogs.length === 0" description="还没有笔记，去发布一篇吧" />
      </van-tab>
      <van-tab title="关注">
        <van-list v-model:loading="loadingFollow" :finished="finishedFollow" finished-text="没有更多了" @load="loadFollow">
          <BlogCard v-for="b in followFeed" :key="b.id" :blog="b" @like="onLike" />
        </van-list>
        <van-empty v-if="finishedFollow && followFeed.length === 0" description="关注的人还没有发笔记" />
      </van-tab>
    </van-tabs>

    <div class="logout-bar">
      <van-button block plain round type="danger" @click="onLogout">退出登录</van-button>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import { useUserStore } from '@/stores/user'
import { myBlogs as myBlogsApi, followBlogs, likeBlog } from '@/api/blog'
import { sign, signCount } from '@/api/user'
import BlogCard from '@/components/BlogCard.vue'

const router = useRouter()
const store = useUserStore()
const tab = ref(0)
const signDays = ref(0)
const signed = ref(false)

const myBlogs = ref([])
const loadingMy = ref(false)
const finishedMy = ref(false)
let myCurrent = 1

const followFeed = ref([])
const loadingFollow = ref(false)
const finishedFollow = ref(false)
let lastId = Date.now()
let offset = 0

onMounted(async () => {
  await store.loadProfile()
  store.loadInfo().catch(() => {})
  try { signDays.value = (await signCount()).data || 0 } catch (e) { /* 忽略 */ }
})

async function loadMy() {
  try {
    const list = (await myBlogsApi(myCurrent)).data || []
    myBlogs.value.push(...list)
    myCurrent++
    if (list.length === 0) finishedMy.value = true
  } catch (e) { finishedMy.value = true } finally { loadingMy.value = false }
}

async function loadFollow() {
  try {
    const r = await followBlogs(lastId, offset)
    const d = r.data || {}
    const list = d.list || []
    followFeed.value.push(...list)
    if (list.length === 0 || d.minTime == null) {
      finishedFollow.value = true
    } else {
      lastId = d.minTime
      offset = d.offset ?? 0
    }
  } catch (e) { finishedFollow.value = true } finally { loadingFollow.value = false }
}

async function onLike(blog) {
  try {
    await likeBlog(blog.id)
    blog.isLike = !blog.isLike
    blog.liked += blog.isLike ? 1 : -1
  } catch (e) { showFailToast(e.message) }
}

async function onSign() {
  try {
    await sign()
    signed.value = true
    signDays.value = (await signCount()).data || signDays.value + 1
    showSuccessToast('签到成功')
  } catch (e) { showFailToast(e.message) }
}

async function onLogout() {
  try {
    await showConfirmDialog({ title: '退出登录', message: '确定要退出吗？' })
  } catch { return }
  await store.logout()
  router.replace('/login')
}
</script>

<style scoped>
.user-card { display: flex; align-items: center; gap: 12px; }
.u-info { flex: 1; }
.u-name { font-size: 16px; font-weight: 600; }
.sign-card { display: flex; justify-content: space-between; align-items: center; }
.logout-bar { padding: 20px 16px; }
</style>
