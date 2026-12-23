<template>
  <div class="panel">
    <div class="panel-head">
      <div class="panel-head-left">
        <h2 class="panel-title">本店优惠券</h2>
        <p class="panel-hint">发放的秒杀券会立即出现在食客端店铺页</p>
      </div>
      <el-button type="primary" @click="dialog = true">发放秒杀券</el-button>
    </div>

    <div class="table-wrap">
      <el-table v-loading="loading" :data="vouchers" stripe>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="title" label="标题" min-width="160" />
        <el-table-column label="售价(元)" width="100">
          <template #default="{ row }"><span class="money">¥{{ (row.payValue / 100).toFixed(2) }}</span></template>
        </el-table-column>
        <el-table-column label="抵扣(元)" width="100">
          <template #default="{ row }">¥{{ (row.actualValue / 100).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column prop="stock" label="库存" width="70" />
        <el-table-column label="生效时间" width="170">
          <template #default="{ row }">{{ fmt(row.beginTime) }}</template>
        </el-table-column>
        <el-table-column label="失效时间" width="170">
          <template #default="{ row }">{{ fmt(row.endTime) }}</template>
        </el-table-column>
        <el-table-column prop="rules" label="使用规则" min-width="200" show-overflow-tooltip>
          <template #default="{ row }"><span class="rules">{{ row.rules || '—' }}</span></template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!loading && vouchers.length === 0" description="还没发放过优惠券，点右上角发一张" image-size="72" />
    </div>

    <el-dialog v-model="dialog" title="发放秒杀券（本店）" width="540px">
      <el-form :model="form" label-width="88px">
        <el-form-item label="标题"><el-input v-model="form.title" placeholder="例如：双人套餐秒杀券" /></el-form-item>
        <el-form-item label="副标题"><el-input v-model="form.subTitle" placeholder="一句话说明亮点" /></el-form-item>
        <el-form-item label="使用规则"><el-input v-model="form.rules" type="textarea" :rows="2"
          placeholder="使用限制、有效期、限购说明" /></el-form-item>
        <el-form-item label="售价(元)"><el-input-number v-model="form.payYuan" :min="0" :precision="2" /></el-form-item>
        <el-form-item label="抵扣(元)"><el-input-number v-model="form.actualYuan" :min="0" :precision="2" /></el-form-item>
        <el-form-item label="库存"><el-input-number v-model="form.stock" :min="1" /></el-form-item>
        <el-form-item label="生效时间">
          <el-date-picker v-model="form.beginTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 100%" />
        </el-form-item>
        <el-form-item label="失效时间">
          <el-date-picker v-model="form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="issuing" @click="issue">发放</el-button>
      </template>
    </el-dialog>
  </div>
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

<style scoped>
.rules { color: var(--z-ink-60); font-size: 12.5px; }
</style>
