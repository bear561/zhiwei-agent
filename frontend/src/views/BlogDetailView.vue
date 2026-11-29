<template>
  <div v-if="blog">
    <van-nav-bar title="探店笔记" left-arrow @click-left="$router.back()" />
    <div class="card author-row">
      <van-image round width="40" height="40" :src="blog.icon || '/imgs/icons/default-icon.png'"
        @click="$router.push(`/user/${blog.userId}`)" />
      <span class="author-name">{{ blog.name }}</span>
      <van-button size="small" :type="followed ? 'default' : 'primary'" round @click="onFollow">
        {{ followed ? '已关注' : '关注' }}
      </van-button>
    </div>

    <div class="card">
      <h3 class="title">{{ blog.title }}</h3>
      <div class="blog-content" v-html="blog.content"></div>
      <div class="img-grid" v-if="imgs.length">
        <van-image v-for="(img, i) in imgs" :key="i" :src="img" fit="cover" height="110" radius="4"
          @click="preview(i)" />
      </div>
    </div>

    <div class="card" v-if="shop" @click="$router.push(`/shop/${shop.id}`)">
      <van-cell :title="shop.name" :label="shop.address" icon="shop-o" is-link :border="false" />
    </div>

    <div class="card" v-if="likes.length">
      <div class="muted">点赞的人</div>
      <div class="likes">
        <van-image v-for="u in likes" :key="u.id" round width="30" height="30"
          :src="u.icon || '/imgs/icons/default-icon.png'" />
      </div>
    </div>

    <div class="card">
      <div class="muted">评论区（功能建设中）</div>
    </div>

    <van-action-bar>
      <van-action-bar-icon :icon="blog.isLike ? 'like' : 'like-o'" :text="String(blog.liked)"
        :color="blog.isLike ? '#ff6633' : '#666'" @click="onLike" />
      <van-action-bar-icon icon="chat-o" text="评论" />
      <van-action-bar-icon icon="star-o" text="收藏" />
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
.author-row { display: flex; align-items: center; gap: 10px; }
.author-name { flex: 1; font-size: 14px; }
.title { margin: 0 0 8px; }
.likes { display: flex; gap: 6px; margin-top: 6px; }
</style>
