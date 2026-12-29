<template>
  <div class="me-page">
    <van-nav-bar title="我的" />

    <div class="card profile-card" v-if="store.profile">
      <van-image round width="60" height="60" :src="store.profile.icon || '/imgs/icons/default-icon.png'"
        class="avatar" />
      <div class="u-info">
        <div class="u-name">{{ store.profile.nickName }}</div>
        <div class="u-meta" v-if="store.info">
          <span>{{ store.info.city || '未填写城市' }}</span>
          <span>{{ store.info.fans || 0 }} 粉丝</span>
          <span>{{ store.info.followee || 0 }} 关注</span>
        </div>
      </div>
      <van-button size="small" plain class="edit-btn" @click="onEdit">编辑</van-button>
    </div>

    <div class="card entry-card" @click="$router.push('/orders')">
      <span class="sign-glyph order-glyph" aria-hidden="true">单</span>
      <div class="sign-text">
        <div class="sign-main">我的订单</div>
        <div class="sign-sub">查看秒杀券订单，待支付的订单可在此支付</div>
      </div>
      <van-icon name="arrow" color="#9aa59e" />
    </div>

    <div class="card sign-card">
      <span class="sign-glyph" aria-hidden="true">签</span>
      <div class="sign-text">
        <div class="sign-main">连续签到 <b class="sign-days">{{ signDays }}</b> 天</div>
        <div class="sign-sub">{{ signed ? '今天已签到，明天继续' : '今天还没签到' }}</div>
      </div>
      <van-button size="small" type="primary" class="sign-btn" :disabled="signed" @click="onSign">
        {{ signed ? '已签到' : '签到' }}
      </van-button>
    </div>

    <van-tabs v-model:active="tab" sticky class="me-tabs" color="#c8442a"
      title-active-color="#1b2a24" title-inactive-color="rgba(27, 42, 36, 0.46)">
      <van-tab title="我的食帖">
        <van-list v-model:loading="loadingMy" :finished="finishedMy"
          :finished-text="loadErrorMy ? '' : '没有更多了'" @load="loadMy">
          <BlogCard v-for="b in myBlogs" :key="b.id" :blog="b" @like="onLike" />
        </van-list>
        <van-empty v-if="loadErrorMy" description="加载失败，点击重试" class="load-error" @click="retryMy" />
        <van-empty v-else-if="finishedMy && myBlogs.length === 0" description="还没发过食帖，写下第一篇吧" />
      </van-tab>
      <van-tab title="关注">
        <van-list v-model:loading="loadingFollow" :finished="finishedFollow"
          :finished-text="loadErrorFollow ? '' : '没有更多了'" @load="loadFollow">
          <BlogCard v-for="b in followFeed" :key="b.id" :blog="b" @like="onLike" />
        </van-list>
        <van-empty v-if="loadErrorFollow" description="加载失败，点击重试" class="load-error" @click="retryFollow" />
        <van-empty v-else-if="finishedFollow && followFeed.length === 0" description="关注的人还没发过食帖" />
      </van-tab>
    </van-tabs>

    <div class="logout-bar">
      <van-button block plain class="logout-btn" @click="onLogout">退出登录</van-button>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showFailToast, showSuccessToast, showToast } from 'vant'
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
const loadErrorMy = ref(false)
let myCurrent = 1

const followFeed = ref([])
const loadingFollow = ref(false)
const finishedFollow = ref(false)
const loadErrorFollow = ref(false)
let lastId = Date.now()
let offset = 0

onMounted(async () => {
  await store.loadProfile()
  store.loadInfo().catch(() => {})
  try {
    signDays.value = (await signCount()).data || 0
  } catch (e) { /* 忽略 */ }
})

function retryMy() {
  myBlogs.value = []
  myCurrent = 1
  finishedMy.value = false
  loadErrorMy.value = false
  loadingMy.value = true
  loadMy()
}

function retryFollow() {
  followFeed.value = []
  lastId = Date.now()
  offset = 0
  finishedFollow.value = false
  loadErrorFollow.value = false
  loadingFollow.value = true
  loadFollow()
}

async function loadMy() {
  try {
    const list = (await myBlogsApi(myCurrent)).data || []
    myBlogs.value.push(...list)
    myCurrent++
    if (list.length === 0) finishedMy.value = true
  } catch (e) {
    loadErrorMy.value = true
    finishedMy.value = true
  } finally { loadingMy.value = false }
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
  } catch (e) {
    loadErrorFollow.value = true
    finishedFollow.value = true
  } finally { loadingFollow.value = false }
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

function onEdit() {
  showToast('个人资料编辑暂未开放')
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
.me-page { padding-bottom: 12px; }

.profile-card { display: flex; align-items: center; gap: 12px; padding: 14px; }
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
.edit-btn { flex-shrink: 0; border-radius: 6px; border-color: var(--z-line); color: var(--z-ink); padding: 0 12px; }

.sign-card { display: flex; align-items: center; gap: 10px; padding: 12px 14px; }
.entry-card { display: flex; align-items: center; gap: 10px; padding: 12px 14px; cursor: pointer; }
.entry-card:active { background: #e2e8df; }
.order-glyph { background: #dbe8e1; color: #235849; }
.sign-glyph {
  flex-shrink: 0;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 6px;
  background: #f5dcd4;
  color: #a2361f;
  font-family: var(--z-serif);
  font-size: 17px;
  font-weight: 700;
}
.sign-text { flex: 1; min-width: 0; }
.sign-main { font-size: 13.5px; color: var(--z-ink); }
.sign-days {
  display: inline-block;
  margin: 0 2px;
  font-family: var(--z-serif);
  font-size: 22px;
  font-weight: 700;
  line-height: 1;
  color: var(--z-red);
}
.sign-sub { margin-top: 2px; font-size: 11.5px; color: var(--z-ink-45); }
.sign-btn { flex-shrink: 0; border-radius: 6px; padding: 0 14px; }

.me-tabs :deep(.van-tabs__wrap) { background: var(--z-paper); border-bottom: 1px solid var(--z-line-soft); }
.me-tabs :deep(.van-tab) { font-size: 14px; letter-spacing: 0.02em; }
.me-tabs :deep(.van-tabs__line) { border-radius: 2px; }

.logout-bar { padding: 18px 16px 8px; }
.logout-btn { height: 42px; border-radius: 8px; border-color: rgba(200, 68, 42, 0.45); color: var(--z-red); background: transparent; }
.load-error { cursor: pointer; }
</style>
