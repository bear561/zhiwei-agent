<template>
  <div>
    <el-row :gutter="16" style="margin-bottom: 16px">
      <el-col :span="6">
        <el-card><el-statistic title="累计订单" :value="stats.totalOrders || 0" /></el-card>
      </el-col>
      <el-col :span="6">
        <el-card><el-statistic title="今日订单" :value="stats.todayOrders || 0" /></el-card>
      </el-col>
      <el-col :span="12">
        <el-card>
          <div class="week">
            <div v-for="d in stats.last7Days || []" :key="d.date" class="day">
              <div class="bar" :style="{ height: barHeight(d.count) }" :title="`${d.date}: ${d.count}`"></div>
              <span>{{ d.date.slice(5) }}</span>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-card v-loading="loading">
      <template #header>
        <div style="display: flex; justify-content: space-between; align-items: center">
          <span>本店订单</span>
          <el-select v-model="status" placeholder="全部状态" clearable style="width: 140px" @change="load(1)">
            <el-option v-for="(label, code) in STATUS" :key="code" :label="label" :value="Number(code)" />
          </el-select>
        </div>
      </template>
      <el-table :data="orders" stripe>
        <el-table-column prop="id" label="订单号" width="200" />
        <el-table-column prop="userId" label="用户ID" width="90" />
        <el-table-column prop="voucherId" label="券ID" width="80" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'warning' : row.status === 2 ? 'success' : 'info'">
              {{ STATUS[row.status] || row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="下单时间" min-width="170">
          <template #default="{ row }">{{ (row.createTime || '').replace('T', ' ') }}</template>
        </el-table-column>
      </el-table>
      <el-pagination style="margin-top: 12px; justify-content: flex-end" layout="prev, pager, next, total"
        :total="total" :page-size="10" :current-page="current" @current-change="load" />
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@/api/http'

const STATUS = { 1: '未支付', 2: '已支付', 3: '已核销', 4: '已取消', 5: '退款中', 6: '已退款' }
const loading = ref(false)
const orders = ref([])
const stats = ref({})
const total = ref(0)
const current = ref(1)
const status = ref(null)

const barHeight = c => Math.max(4, Math.min(60, c * 12)) + 'px'

async function load(page = 1) {
  current.value = page
  loading.value = true
  try {
    const r = await http.get('/admin/orders', { params: { current: page, status: status.value ?? undefined } })
    orders.value = r.data
    total.value = r.total || 0
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  load()
  try {
    const r = await http.get('/admin/stats')
    stats.value = r.data
  } catch (e) {
    ElMessage.error(e.message)
  }
})
</script>

<style scoped>
.week { display: flex; gap: 10px; align-items: flex-end; height: 80px; }
.day { display: flex; flex-direction: column; align-items: center; gap: 4px; font-size: 11px; color: #909399; }
.bar { width: 18px; background: #ff6633; border-radius: 3px 3px 0 0; }
</style>