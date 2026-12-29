<template>
  <div v-if="blog" class="blog-page">
    <van-nav-bar title="探店食帖" left-arrow @click-left="$router.back()" />

    <div class="card author-row">
      <van-image round width="40" height="40" :src="blog.icon || '/imgs/icons/default-icon.png'"
        class="avatar" @click="$router.push(`/user/${blog.userId}`)" />
      <span class="author-name">{{ blog.name }}</span>
      <van-button size="small" :type="followed ? 'default' : 'primary'" class="follow-btn" @click="onFollow">
        {{ followed ? '已关注' : '关注' }}
      </van-button>
    </div>

    <article class="card post-card">
      <h1 class="title">{{ blog.title }}</h1>
      <div class="blog-content" v-html="sanitizeHtml(blog.content)"></div>
      <div class="img-grid" v-if="imgs.length">
        <van-image v-for="(img, i) in imgs" :key="i" :src="img" fit="cover" height="110" radius="6"
          @click="preview(i)" />
      </div>
    </article>

    <div v-if="shop" class="card shop-link" @click="$router.push(`/shop/${shop.id}`)">
      <span class="shop-glyph" aria-hidden="true">店</span>
      <div class="shop-meta">
        <div class="shop-name">{{ shop.name }}</div>
        <div class="shop-addr">{{ shop.address }}</div>
      </div>
      <van-icon name="arrow" color="#9aa59e" />
    </div>

    <div class="card likes-card" v-if="likes.length">
      <div class="likes-label">赞过的人</div>
      <div class="likes">
        <van-image v-for="u in likes" :key="u.id" round width="30" height="30" class="like-avatar"
          :src="u.icon || '/imgs/icons/default-icon.png'" />
      </div>
    </div>

    <div class="card comment-placeholder">
      <span class="comment-glyph" aria-hidden="true">评</span>
      <span class="comment-text">评论区还在搭建中，很快就能在这里聊味道</span>
    </div>

    <van-action-bar class="post-bar">
      <van-action-bar-icon :icon="blog.isLike ? 'like' : 'like-o'" :text="String(blog.liked)"
        :color="blog.isLike ? '#c8442a' : '#1b2a24'" @click="onLike" />
      <van-action-bar-icon icon="chat-o" text="评论" color="#1b2a24" />
      <van-action-bar-icon icon="star-o" text="收藏" color="#1b2a24" />
    </van-action-bar>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showFailToast, showImagePreview } from 'vant'
import { blogById, likeBlog, blogLikes } from '@/api/blog'
import { shopById } from '@/api/shop'
import { follow, isFollow } from '@/api/follow'
import { sanitizeHtml } from '@/utils/markdown'

const route = useRoute()
const router = useRouter()
const blog = ref(null)
const shop = ref(null)
const likes = ref([])
const followed = ref(false)
const imgs = computed(() => (blog.value?.images || '').split(',').filter(Boolean))

onMounted(async () => {
  const id = route.params.id
  blog.value = (await blogById(id)).data
  if (blog.value.shopId) {
    shop.value = (await shopById(blog.value.shopId)).data
  }
  likes.value = (await blogLikes(id)).data || []
  // 游客不查关注状态（接口需登录），按钮点击时再引导登录
  if (sessionStorage.getItem('token')) {
    followed.value = (await isFollow(blog.value.userId)).data
  }
})

function preview(i) { showImagePreview({ images: imgs.value, startPosition: i }) }

async function onLike() {
  if (!sessionStorage.getItem('token')) return router.push('/login')
  try {
    await likeBlog(blog.value.id)
    blog.value.isLike = !blog.value.isLike
    blog.value.liked += blog.value.isLike ? 1 : -1
  } catch (e) { showFailToast(e.message) }
}

async function onFollow() {
  if (!sessionStorage.getItem('token')) return router.push('/login')
  try {
    await follow(blog.value.userId, !followed.value)
    followed.value = !followed.value
  } catch (e) { showFailToast(e.message) }
}
</script>

<style scoped>
.blog-page { padding-bottom: 18px; }

.author-row { display: flex; align-items: center; gap: 10px; padding: 10px 12px; }
.avatar { flex-shrink: 0; background: var(--z-paper); }
.author-name { flex: 1; font-size: 14.5px; font-weight: 600; color: var(--z-ink); }
.follow-btn { border-radius: 6px; padding: 0 14px; }

.post-card { padding: 16px 16px 18px; }
.post-card .title {
  margin: 0 0 12px;
  font-family: var(--z-serif);
  font-size: 21px;
  font-weight: 700;
  line-height: 1.42;
  letter-spacing: 0.02em;
  color: var(--z-ink);
}
.post-card .blog-content { color: var(--z-ink); }
.post-card .img-grid { margin-top: 12px; }

.shop-link { display: flex; align-items: center; gap: 10px; cursor: pointer; padding: 11px 12px; }
.shop-glyph {
  flex-shrink: 0;
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 6px;
  background: #dbe8e1;
  color: #235849;
  font-family: var(--z-serif);
  font-size: 16px;
  font-weight: 700;
}
.shop-meta { flex: 1; min-width: 0; }
.shop-name {
  font-family: var(--z-serif);
  font-size: 15.5px;
  font-weight: 700;
  letter-spacing: 0.01em;
  color: var(--z-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.shop-addr { margin-top: 2px; font-size: 12px; color: var(--z-ink-45); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

.likes-card { padding: 10px 12px; }
.likes-label { font-size: 12px; color: var(--z-ink-45); }
.likes { display: flex; gap: 8px; margin-top: 8px; flex-wrap: wrap; }
.like-avatar { border: 1px solid var(--z-line-soft); background: var(--z-paper); }

.comment-placeholder { display: flex; align-items: center; gap: 10px; padding: 11px 12px; }
.comment-glyph {
  flex-shrink: 0;
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  background: #f3e6c8;
  color: #7c5711;
  font-family: var(--z-serif);
  font-size: 14px;
  font-weight: 700;
}
.comment-text { font-size: 12.5px; color: var(--z-ink-45); line-height: 1.5; }

.post-bar {
  --van-action-bar-background: var(--z-card);
  --van-action-bar-icon-text-color: var(--z-ink-60);
  --van-action-bar-icon-size: 19px;
  border-top: 1px solid var(--z-line-soft);
}
</style>
