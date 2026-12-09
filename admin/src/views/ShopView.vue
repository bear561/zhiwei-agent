<template>
  <el-card v-loading="loading">
    <template #header>店铺维护（仅本店）</template>
    <el-form :model="form" label-width="90px" style="max-width: 640px">
      <el-form-item label="店铺名称"><el-input v-model="form.name" /></el-form-item>
      <el-form-item label="商圈"><el-input v-model="form.area" /></el-form-item>
      <el-form-item label="地址"><el-input v-model="form.address" /></el-form-item>
      <el-form-item label="人均(元)"><el-input-number v-model="form.avgPrice" :min="0" /></el-form-item>
      <el-form-item label="营业时间"><el-input v-model="form.openHours" placeholder="10:00-22:00" /></el-form-item>
      <el-form-item label="图片">
        <div class="imgs">
          <el-image v-for="(img, i) in imageList" :key="i" :src="imgUrl(img)" fit="cover" class="thumb" />
        </div>
        <el-upload action="/api/upload/blog" :show-file-list="false" :on-success="onUploaded" accept="image/*">
          <el-button size="small">上传图片</el-button>
        </el-upload>
      </el-form-item>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
    </el-form>
  </el-card>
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
.imgs { display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; }
.thumb { width: 80px; height: 80px; border-radius: 6px; }
</style>