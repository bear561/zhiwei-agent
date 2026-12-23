<template>
  <div class="edit-page">
    <van-nav-bar title="写食帖" left-arrow @click-left="$router.back()" />

    <div class="card editor">
      <div class="uploader-wrap">
        <van-uploader v-model="files" :after-read="afterRead" @delete="onDelete" multiple :max-count="9"
          class="uploader" />
      </div>
      <van-field v-model="title" placeholder="给这篇食帖起个标题" maxlength="100" :border="false"
        class="title-field" />
      <van-field v-model="content" type="textarea" rows="6" autosize placeholder="说说味道、环境和值得点的菜…"
        :border="false" class="content-field" />
      <van-cell title="关联商户" :value="shop ? shop.name : '选择商户'" is-link :border="false"
        class="shop-cell" @click="showShop = true" />
    </div>

    <div class="submit-bar">
      <van-button block type="primary" :loading="submitting" class="publish-btn" @click="onSubmit">发布食帖</van-button>
    </div>

    <van-popup v-model:show="showShop" position="bottom" round :style="{ height: '64%' }">
      <div class="popup-body">
        <div class="popup-title">关联商户</div>
        <van-search v-model="shopKw" placeholder="搜索商户名称" background="transparent" class="popup-search"
          @search="searchShops" />
        <van-cell v-for="s in shopResults" :key="s.id" :title="s.name" :label="s.address" clickable
          @click="pickShop(s)" />
        <van-empty v-if="!shopResults.length" description="输入店名找找看" image-size="56" />
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { showFailToast, showSuccessToast } from 'vant'
import { uploadBlog, deleteBlogPic } from '@/api/upload'
import { shopsByName } from '@/api/shop'
import { saveBlog } from '@/api/blog'
import { compressImage, isAcceptedImage, MAX_UPLOAD_BYTES } from '@/utils/image'

const router = useRouter()
const files = ref([]) // {url, rawPath, file}
const title = ref('')
const content = ref('')
const shop = ref(null)
const showShop = ref(false)
const shopKw = ref('')
const shopResults = ref([])
const submitting = ref(false)

async function afterRead(item) {
  const list = Array.isArray(item) ? item : [item]
  for (const it of list) {
    const file = it.file
    if (!isAcceptedImage(file)) {
      it.status = 'failed'
      showFailToast('只支持 JPG/PNG/WebP/GIF 图片')
      continue
    }
    if (file.size > MAX_UPLOAD_BYTES) {
      it.status = 'failed'
      showFailToast('单张图片不能超过 10MB')
      continue
    }
    it.status = 'uploading'
    try {
      const uploadFile = await compressImage(file)
      if (uploadFile.size > MAX_UPLOAD_BYTES) throw new Error('图片压缩后仍超过 10MB，请换一张')
      const r = await uploadBlog(uploadFile)
      it.rawPath = r.data // 原始路径 /blogs/...（删除时用）
      it.url = '/imgs' + r.data
      it.status = 'done'
    } catch (e) {
      it.status = 'failed'
      showFailToast(e.message)
    }
  }
}

async function onDelete(item) {
  if (item.rawPath) {
    try { await deleteBlogPic(item.rawPath) } catch (e) { /* 静默 */ }
  }
}

async function searchShops() {
  if (!shopKw.value.trim()) return
  shopResults.value = (await shopsByName(shopKw.value.trim(), 1)).data || []
}

function pickShop(s) { shop.value = s; showShop.value = false }

async function onSubmit() {
  if (!title.value.trim()) return showFailToast('请填写标题')
  if (!content.value.trim()) return showFailToast('请填写内容')
  const done = files.value.filter(f => f.url)
  if (done.length === 0) return showFailToast('请至少上传一张图片')
  submitting.value = true
  try {
    await saveBlog({
      title: title.value,
      content: content.value.replace(/\n/g, '<br/>'),
      images: done.map(f => f.url).join(','),
      shopId: shop.value?.id
    })
    showSuccessToast('食帖已发布')
    router.replace('/me')
  } catch (e) { showFailToast(e.message) } finally { submitting.value = false }
}
</script>

<style scoped>
.edit-page { padding-bottom: 18px; }

.editor { padding: 14px 14px 6px; }

.uploader-wrap { padding-bottom: 2px; }
.uploader :deep(.van-uploader__upload) {
  width: 76px;
  height: 76px;
  margin: 0 8px 8px 0;
  border: 1px dashed rgba(27, 42, 36, 0.3);
  border-radius: 8px;
  background: #ffffff;
}
.uploader :deep(.van-uploader__preview) { margin: 0 8px 8px 0; }
.uploader :deep(.van-uploader__preview-image) { width: 76px; height: 76px; border-radius: 8px; }

.title-field { padding: 14px 0 12px; border-top: 1px dashed var(--z-line); }
.title-field :deep(.van-field__control) {
  font-family: var(--z-serif);
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--z-ink);
}
.title-field :deep(.van-field__control::placeholder) { color: var(--z-ink-45); font-weight: 400; }

.content-field { padding: 2px 0 12px; }
.content-field :deep(.van-field__control) { font-size: 14.5px; line-height: 1.8; color: var(--z-ink); }
.content-field :deep(.van-field__control::placeholder) { color: var(--z-ink-45); }

.shop-cell { padding: 12px 0 4px; border-top: 1px dashed var(--z-line); }
.shop-cell :deep(.van-cell__title) { flex: none; width: 72px; font-size: 13px; color: var(--z-ink-60); }
.shop-cell :deep(.van-cell__value) { font-size: 13px; color: var(--z-ink); }

.submit-bar { padding: 16px 12px 0; }
.publish-btn {
  height: 44px;
  border-radius: 8px;
  font-family: var(--z-serif);
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.popup-body { padding-bottom: 16px; }
.popup-title { padding: 16px 16px 4px; font-family: var(--z-serif); font-size: 18px; font-weight: 700; color: var(--z-ink); }
.popup-search { padding: 6px 10px; }
.popup-search :deep(.van-search__content) {
  background: var(--z-paper);
  border: 1px solid var(--z-line);
  border-radius: 8px;
}
</style>
