<template>
  <div>
    <PageHeader
      title="经营看板"
      description="今日总营业额（售卡 + 课时 + 充值）、核销人次、新增会员、预约与完成、课时消耗、待处理提醒；近 7 日趋势与本月教练产能。只读。"
    >
      <template #actions>
        <el-date-picker
          v-model="date"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="选择日期"
          style="width: 160px"
          @change="load"
        />
        <el-button link type="primary" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-row :gutter="16" v-loading="loading">
      <el-col :xs="12" :md="6" v-for="card in kpis" :key="card.label">
        <el-card shadow="never" class="kpi">
          <div class="kpi__label">{{ card.label }}</div>
          <div class="kpi__value" :class="card.cls">{{ card.value }}</div>
          <div class="kpi__hint">{{ card.hint }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" class="mt">
      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header><b>近 7 日趋势</b></template>
          <div class="trend">
            <div v-for="d in trend" :key="d.date" class="trend__col">
              <div class="trend__bars">
                <div
                  class="trend__bar trend__bar--checkin"
                  :style="{ height: barHeight(d.checkins, maxCheckin) }"
                  :title="`核销 ${d.checkins} 人次`"
                />
                <div
                  class="trend__bar trend__bar--sales"
                  :style="{ height: barHeight(Number(d.salesAmount), maxSales) }"
                  :title="`售卡额 ${d.salesAmount}`"
                />
              </div>
              <div class="trend__date">{{ d.date }}</div>
            </div>
          </div>
          <div class="legend">
            <span><i class="dot dot--checkin" />核销人次</span>
            <span><i class="dot dot--sales" />售卡额</span>
          </div>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header><b>本月教练产能（学员人次 / 完成班次 / 上课提成）</b></template>
          <el-table :data="ranking" size="small" stripe empty-text="本月还没有教练数据">
            <el-table-column prop="coachName" label="教练" />
            <el-table-column prop="level" label="等级" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="row.level === 'SENIOR' ? 'warning' : 'info'">
                  {{ row.level === 'SENIOR' ? '高级' : '初级' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="completedLessons" label="学员人次" width="100" align="center" />
            <el-table-column prop="completedSessions" label="完成班次" width="100" align="center" />
            <el-table-column prop="teachingCommission" label="上课提成" width="110" align="right" />
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHeader from '../../components/PageHeader.vue'
import { getDashboard } from '../../api/dashboard'

const loading = ref(false)
const date = ref('')
const data = ref({})

const kpis = computed(() => [
  {
    label: '今日总营业额',
    value: `¥${data.value.totalRevenue ?? '0.00'}`,
    hint: '售卡 + 课时 + 充值',
    cls: 'kpi__value--total'
  },
  {
    label: '售卡营业额',
    value: `¥${data.value.cardSalesAmount ?? '0.00'}`,
    hint: `本日办卡 ${data.value.cardsIssued ?? 0} 张`,
    cls: 'kpi__value--money'
  },
  {
    label: '课时营业额',
    value: `¥${data.value.courseSalesAmount ?? '0.00'}`,
    hint: `本日售出 ${data.value.courseLessonsSold ?? 0} 节课`,
    cls: 'kpi__value--course'
  },
  {
    label: '充值营业额',
    value: `¥${data.value.rechargeAmount ?? '0.00'}`,
    hint: '储值卡充值合计',
    cls: 'kpi__value--recharge'
  },
  { label: '核销人次', value: data.value.checkins ?? 0, hint: `消耗课时 ${data.value.creditsConsumed ?? 0}`, cls: '' },
  { label: '新增会员', value: data.value.newMembers ?? 0, hint: `预约 ${data.value.bookingsCreated ?? 0} 笔`, cls: '' },
  { label: '待处理提醒', value: data.value.remindersPending ?? 0, hint: '未标记已处理', cls: 'kpi__value--warn' }
])

const trend = computed(() => data.value.trend || [])
const ranking = computed(() => data.value.coachRanking || [])
const maxCheckin = computed(() => Math.max(1, ...trend.value.map((d) => d.checkins || 0)))
const maxSales = computed(() => Math.max(1, ...trend.value.map((d) => Number(d.salesAmount) || 0)))

function barHeight(value, max) {
  const ratio = Math.max(0.04, (Number(value) || 0) / max)
  return `${Math.round(ratio * 100)}%`
}

async function load() {
  loading.value = true
  try {
    data.value = await getDashboard(date.value || undefined)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.kpi {
  margin-bottom: 16px;
}
.kpi__label {
  color: #909399;
  font-size: 13px;
}
.kpi__value {
  font-size: 26px;
  font-weight: 600;
  margin: 6px 0 2px;
}
.kpi__value--money {
  color: #409eff;
}
.kpi__value--course {
  color: #67c23a;
}
.kpi__value--recharge {
  color: #e6a23c;
}
.kpi__value--total {
  color: #f56c6c;
}
.kpi__value--warn {
  color: #e6a23c;
}
.kpi__hint {
  color: #b1b3b8;
  font-size: 12px;
}
.mt {
  margin-top: 4px;
}
.trend {
  display: flex;
  align-items: flex-end;
  gap: 12px;
  height: 200px;
  padding: 0 4px;
}
.trend__col {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  height: 100%;
}
.trend__bars {
  flex: 1;
  width: 100%;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  gap: 4px;
}
.trend__bar {
  width: 45%;
  border-radius: 3px 3px 0 0;
  min-height: 2px;
  transition: height 0.3s;
}
.trend__bar--checkin {
  background: #409eff;
}
.trend__bar--sales {
  background: #67c23a;
}
.trend__date {
  margin-top: 6px;
  font-size: 12px;
  color: #909399;
}
.legend {
  display: flex;
  gap: 16px;
  margin-top: 12px;
  font-size: 12px;
  color: #909399;
}
.dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 2px;
  margin-right: 4px;
}
.dot--checkin {
  background: #409eff;
}
.dot--sales {
  background: #67c23a;
}
</style>
