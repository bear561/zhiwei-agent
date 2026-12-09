<template>
  <el-card v-loading="loading">
    <template #header>
      <div style="display: flex; justify-content: space-between; align-items: center">
        <span>本店优惠券</span>
        <el-button type="primary" size="small" @click="dialog = true">发放秒杀券</el-button>
      </div>
    </template>
    <el-table :data="vouchers" stripe>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="title" label="标题" min-width="160" />
      <el-table-column label="售价(元)" width="90">
        <template #default="{ row }">{{ (row.payValue / 100).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column label="抵扣(元)" width="90">
        <template #default="{ row }">{{ (row.actualValue / 100).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column prop="stock" label="库存" width="70" />
      <el-table-column label="生效时间" width="170">
        <template #default="{ row }">{{ fmt(row.beginTime) }}</template>
      </el-table-column>
      <el-table-column label="失效时间" width="170">
        <template #default="{ row }">{{ fmt(row.endTime) }}</template>
      </el-table-column>
      <el-table-column prop="rules" label="使用规则" min-width="200" show-overflow-tooltip />
    </el-table>

    <el-dialog v-model="dialog" title="发放秒杀券（本店）" width="520px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="标题"><el-input v-model="form.title" /></el-form-item>
        <el-form-item label="副标题"><el-input v-model="form.subTitle" /></el-form-item>
        <el-form-item label="使用规则"><el-input v-model="form.rules" type="textarea" :rows="2" /></el-form-item>
        <el-form-item label="售价(元)"><el-input-number v-model="form.payYuan" :min="0" :precision="2" /></el-form-item>
        <el-form-item label="抵扣(元)"><el-input-number v-model="form.actualYuan" :min="0" :precision="2" /></el-form-item>
        <el-form-item label="库存"><el-input-number v-model="form.stock" :min="1" /></el-form-item>
        <el-form-item label="生效时间">
          <el-date-picker v-model="form.beginTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" />
        </el-form-item>
        <el-form-item label="失效时间">
          <el-date-picker v-model="form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="issuing" @click="issue">发放</el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@/api/http'

const loading = ref(false)
const issuing = ref(false)
const dialog = ref(false)
const vouchers = ref([])
const form = reactive({
  title: '', subTitle: '', rules: '', payYuan: 1, actualYuan: 10, stock: 10,
  beginTime: '', endTime: ''
})
const fmt = t => (t || '').replace('T', ' ')

async function load() {
  loading.value = true
  try {
    const r = await http.get('/admin/vouchers')
    vouchers.value = r.data
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}
onMounted(load)

async function issue() {
  if (!form.title || !form.beginTime || !form.endTime) return ElMessage.warning('标题与起止时间必填')
  issuing.value = true
  try {
    const r = await http.post('/admin/voucher/seckill', {
      title: form.title, subTitle: form.subTitle, rules: form.rules,
      payValue: Math.round(form.payYuan * 100), actualValue: Math.round(form.actualYuan * 100),
      type: 1, stock: form.stock, beginTime: form.beginTime, endTime: form.endTime
    })
    ElMessage.success(`发放成功，券 ID ${r.data}`)
    dialog.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    issuing.value = false
  }
}
</script>