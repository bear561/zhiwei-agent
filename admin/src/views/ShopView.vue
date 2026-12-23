<template>
  <div class="panel">
    <div class="panel-head">
      <div class="panel-head-left">
        <h2 class="panel-title">店铺维护</h2>
        <p class="panel-hint">店名、商圈、营业时间与门头图会同步到食客端的店铺页</p>
      </div>
    </div>

    <div class="panel-body" v-loading="loading">
      <el-form :model="form" label-position="top" class="shop-form">
        <div class="form-grid">
          <el-form-item label="店铺名称">
            <el-input v-model="form.name" />
          </el-form-item>
          <el-form-item label="商圈">
            <el-input v-model="form.area" />
          </el-form-item>
          <el-form-item label="地址" class="span-2">
            <el-input v-model="form.address" />
          </el-form-item>
          <el-form-item label="人均(元)">
            <el-input-number v-model="form.avgPrice" :min="0" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="营业时间">
            <el-input v-model="form.openHours" placeholder="10:00-22:00" />
          </el-form-item>
          <el-form-item label="门头与菜品图" class="span-2">
            <div class="imgs">
              <div v-for="(img, i) in imageList" :key="i" class="thumb-wrap">
                <el-image :src="imgUrl(img)" fit="cover" class="thumb" />
              </div>
              <el-upload action="/api/upload/blog" :show-file-list="false" :on-success="onUploaded"
                :headers="uploadHeaders" :before-upload="beforeUpload" :on-error="onUploadError" accept="image/*">
                <button type="button" class="upload-tile" aria-label="上传图片">
                  <span class="plus" aria-hidden="true">＋</span>
                  <span>上传图片</span>
                </button>
              </el-upload>
            </div>
            <p class="upload-hint">上传后点「保存店铺信息」生效</p>
          </el-form-item>
        </div>
        <div class="form-actions">
          <el-button type="primary" size="large" :loading="saving" @click="save">保存店铺信息</el-button>
        </div>
      </el-form>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@/api/http'

const loading = ref(false)
const saving = ref(false)
const form = reactive({ id: null, name: '', area: '', address: '', avgPrice: 0, openHours: '', images: '' })
const imageList = computed(() => (form.images || '').split(',').filter(Boolean))
const imgUrl = p => (p.startsWith('http') ? p : '/imgs' + p)
const uploadHeaders = computed(() => ({ authorization: sessionStorage.getItem('adminToken') || '' }))

function beforeUpload(file) {
  if (!file.type.startsWith('image/')) {
    ElMessage.error('请选择图片文件')
    return false
  }
  if (file.size > 10 * 1024 * 1024) {
    ElMessage.error('单张图片不能超过 10MB')
    return false
  }
  return true
}

function onUploadError(err) {
  ElMessage.error(err?.status === 401 ? '登录已过期，请重新登录后再上传' : '上传失败，请稍后重试')
}

onMounted(async () => {
  loading.value = true
  try {
    const r = await http.get('/admin/shop')
    Object.assign(form, r.data)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
})

function onUploaded(res) {
  if (res.success) {
    form.images = (form.images ? form.images + ',' : '') + res.data
    ElMessage.success('上传成功，保存后生效')
  } else {
    ElMessage.error(res.errorMsg || '上传失败')
  }
}

async function save() {
  saving.value = true
  try {
    await http.put('/admin/shop', form)
    ElMessage.success('保存成功（C 端缓存已失效）')
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.shop-form { max-width: 800px; }
.form-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 22px; }
.span-2 { grid-column: 1 / -1; }

.imgs { width: 100%; display: flex; flex-wrap: wrap; gap: 10px; align-items: flex-start; }
.thumb-wrap {
  width: 92px;
  height: 92px;
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid var(--z-line);
  background: var(--z-paper);
}
.thumb { width: 100%; height: 100%; display: block; }
.upload-tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  width: 92px;
  height: 92px;
  border: 1px dashed rgba(27, 42, 36, 0.32);
  border-radius: 8px;
  background: #ffffff;
  color: var(--z-ink-60);
  font-family: inherit;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.15s ease, color 0.15s ease;
}
.upload-tile:hover { border-color: var(--z-red); color: var(--z-red); }
.plus { font-family: var(--z-serif); font-size: 20px; line-height: 1; }
.upload-hint { margin: 8px 0 0; font-size: 12px; color: var(--z-ink-45); }

.form-actions { padding-top: 4px; }
.form-actions .el-button { height: 40px; padding: 0 22px; }

@media (max-width: 820px) {
  .form-grid { grid-template-columns: 1fr; }
}
</style>
