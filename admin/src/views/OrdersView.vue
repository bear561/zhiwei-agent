<template>
  <div class="orders-page">
    <div class="stat-row">
      <div class="panel stat-card">
        <div class="stat-label">累计订单</div>
        <div class="stat-num">{{ stats.totalOrders || 0 }}</div>
        <div class="stat-sub">自开店以来的全部订单</div>
      </div>
      <div class="panel stat-card">
        <div class="stat-label">今日订单</div>
        <div class="stat-num red">{{ stats.todayOrders || 0 }}</div>
        <div class="stat-sub">今天新下单的数量</div>
      </div>
      <div class="panel chart-card">
        <div class="chart-head">
          <span class="chart-title">近 7 日订单</span>
          <span class="chart-hint">按天统计</span>
        </div>
        <div class="week">
          <div v-for="d in stats.last7Days || []" :key="d.date" class="day">
            <span class="day-count">{{ d.count ?? 0 }}</span>
            <div class="bar" :class="{ hot: d.count > 0 && d.count === maxDayCount }"
              :style="{ height: barHeight(d.count) }" :title="`${d.date}: ${d.count}`"></div>
            <span class="day-label">{{ d.date.slice(5) }}</span>
          </div>
        </div>
      </div>
    </div>

    <div class="panel orders-panel">
      <div class="panel-head">
        <div class="panel-head-left">
          <h2 class="panel-title">本店订单</h2>
          <p class="panel-hint">只展示绑定本店的订单，按下单时间倒序排列</p>
        </div>
        <el-select v-model="status" placeholder="全部状态" clearable style="width: 150px" @change="load(1)">
          <el-option v-for="(label, code) in STATUS" :key="code" :label="label" :value="Number(code)" />
        </el-select>
      </div>
      <div class="table-wrap">
        <el-table v-loading="loading" :data="orders" stripe>
          <el-table-column prop="id" label="订单号" width="210">
            <template #default="{ row }"><span class="order-no">{{ row.id }}</span></template>
          </el-table-column>
          <el-table-column prop="userId" label="用户 ID" width="100" />
          <el-table-column prop="voucherId" label="券 ID" width="90" />
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <span class="status-chip" :class="statusClass(row.status)">{{ STATUS[row.status] || row.status }}</span>
            </template>
          </el-table-column>
          <el-table-column label="下单时间" min-width="180">
            <template #default="{ row }">{{ (row.createTime || '').replace('T', ' ').slice(0, 19) }}</template>
          </el-table-column>
        </el-table>
        <div class="pager">
          <el-pagination layout="prev, pager, next, total" :total="total" :page-size="10" :current-page="current"
            @current-change="load" />
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import http from '@/api/http'

const STATUS = { 1: '未支付', 2: '已支付', 3: '已核销', 4: '已取消', 5: '退款中', 6: '已退款' }
const loading = ref(false)
const orders = ref([])
const stats = ref({})
const total = ref(0)
const current = ref(1)
const status = ref(null)

const maxDayCount = computed(() => Math.max(0, ...(stats.value.last7Days || []).map(d => d.count || 0)))
// 柱高按当日最大值归一化，演示数据量小也能看清走势
const barHeight = c => (!c ? '3px' : Math.max(10, Math.round((c / (maxDayCount.value || 1)) * 52)) + 'px')
const statusClass = s => (s === 2 || s === 3 ? 'done' : s === 1 || s === 5 ? 'wait' : 'off')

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
.stat-row {
  display: grid;
  grid-template-columns: 190px 190px minmax(0, 1fr);
  gap: 16px;
  margin-bottom: 18px;
}
.stat-card { padding: 18px 20px; display: flex; flex-direction: column; min-height: 138px; }
.stat-label { font-size: 12.5px; color: var(--z-ink-45); letter-spacing: 0.02em; }
.stat-num {
  margin: 10px 0 6px;
  font-family: var(--z-serif);
  font-size: 38px;
  font-weight: 700;
  line-height: 1.1;
  color: var(--z-ink);
}
.stat-num.red { color: var(--z-red); }
.stat-sub { margin-top: auto; font-size: 12px; color: var(--z-ink-45); }

.chart-card { padding: 16px 20px 14px; display: flex; flex-direction: column; min-width: 0; }
.chart-head { display: flex; align-items: baseline; justify-content: space-between; margin-bottom: 10px; }
.chart-title { font-family: var(--z-serif); font-size: 15px; font-weight: 700; letter-spacing: 0.02em; color: var(--z-ink); }
.chart-hint { font-size: 11.5px; color: var(--z-ink-45); }
.week { flex: 1; display: flex; align-items: flex-end; justify-content: space-around; gap: 8px; min-height: 96px; }
.day { display: flex; flex-direction: column; align-items: center; gap: 4px; min-width: 28px; }
.day-count { font-size: 10.5px; color: var(--z-ink-45); font-variant-numeric: tabular-nums; }
.bar {
  width: 20px;
  background: rgba(27, 42, 36, 0.62);
  border-radius: 2px 2px 0 0;
}
.bar.hot { background: var(--z-red); }
.day-label { font-size: 11px; color: var(--z-ink-45); }

.table-wrap { padding-bottom: 6px; }
.order-no { font-family: var(--z-serif); font-weight: 700; color: var(--z-ink); }
.pager { display: flex; justify-content: flex-end; padding: 12px 12px 8px; }

@media (max-width: 980px) {
  .stat-row { grid-template-columns: 1fr 1fr; }
  .chart-card { grid-column: 1 / -1; }
}
</style>
