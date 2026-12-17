<template>
  <div>
    <PageHeader
      title="提成与工资预览"
      description="金额只来自华为云函数计算结果，页面只读、不可编辑；每笔提成保留云端计算流水号作为来源凭证。导出 CSV 仅包含上课提成（任务书 V9），完整提成见工资结算。"
    >
      <template #actions>
        <el-tag type="success">只读 · 云端计算</el-tag>
      </template>
    </PageHeader>

    <el-card shadow="never" class="filter-card">
      <el-form inline>
        <el-form-item v-if="isManager" label="教练">
          <el-select v-model="coachId" style="width: 160px" @change="loadPreview">
            <el-option
              v-for="coach in coachOptions"
              :key="coach.id"
              :label="`${coach.name}（${coach.level === 'SENIOR' ? '高级' : '初级'}）`"
              :value="coach.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="月份">
          <el-date-picker
            v-model="period"
            type="month"
            format="YYYY-MM"
            value-format="YYYY-MM"
            style="width: 140px"
            @change="loadPreview"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadPreview">查询</el-button>
          <el-button v-if="isManager" :loading="exporting" @click="exportCsv">
            导出上课提成 CSV
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-row :gutter="16">
      <el-col :xs="24" :md="8">
        <el-card shadow="never" class="summary-card">
          <div class="summary-label">工资预览合计</div>
          <div class="summary-value">¥{{ formatMoney(preview.total) }}</div>
          <el-descriptions :column="1" size="small" border class="summary-desc">
            <el-descriptions-item label="销售提成">
              ¥{{ formatMoney(preview.salesCommission) }}
            </el-descriptions-item>
            <el-descriptions-item label="上课提成">
              ¥{{ formatMoney(preview.teachingCommission) }}
            </el-descriptions-item>
            <el-descriptions-item label="教练">
              {{ coachName(preview.coachId) }}
            </el-descriptions-item>
            <el-descriptions-item label="月份">
              {{ preview.period || '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="云端计算流水号">
              <el-tag v-if="preview.cloudTraceId" size="small" type="success">
                {{ preview.cloudTraceId }}
              </el-tag>
              <span v-else>—</span>
            </el-descriptions-item>
          </el-descriptions>
          <el-alert
            class="summary-tip"
            type="info"
            :closable="false"
            show-icon
            title="没有编辑入口"
            description="提成由规则计算，任何角色（包括店长）都不能手工修改单笔或合计。"
          />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="16">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>提成明细</b>
              <el-button link type="primary" @click="loadPreview">刷新</el-button>
            </div>
          </template>

          <el-table :data="preview.rows" size="small" stripe empty-text="该月没有提成记录">
            <el-table-column label="生成时间" width="165">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="类型" width="100">
              <template #default="{ row }">{{ commissionTypeLabel(row.type) }}</template>
            </el-table-column>
            <el-table-column label="基数" width="100" align="right">
              <template #default="{ row }">¥{{ formatMoney(row.baseAmount) }}</template>
            </el-table-column>
            <el-table-column prop="coefficient" label="系数" width="75" align="center" />
            <el-table-column prop="sessions" label="节数" width="70" align="center" />
            <el-table-column label="提成" width="100" align="right">
              <template #default="{ row }">
                <b>¥{{ formatMoney(row.amount) }}</b>
              </template>
            </el-table-column>
            <el-table-column prop="cloudTraceId" label="云端计算流水号" min-width="180" show-overflow-tooltip />
          </el-table>

          <div class="total-row">
            合计：<b>¥{{ formatMoney(preview.total) }}</b>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { exportCommission, previewCommission } from '../../api/commission'
import { useUserStore } from '../../stores/user'
import { coachOptions, loadCoachOptions, coachName } from '../../utils/coaches'
import {
  commissionTypeLabel,
  formatDateTime,
  formatMoney
} from '../../utils/format'

const userStore = useUserStore()
const isManager = userStore.role === 'MANAGER'

// 店长默认看王教练；教练登录时后端按 token 解析本人，coachId 仅作展示
const coachId = ref(isManager ? 2 : userStore.user?.coachId || 2)
const period = ref('2026-12')
const exporting = ref(false)

const preview = reactive({
  coachId: coachId.value,
  rows: [],
  total: '0.00',
  salesCommission: '0.00',
  teachingCommission: '0.00',
  cloudTraceId: null,
  period: '',
  editable: false
})

const queryParams = computed(() => {
  const params = { period: period.value }
  if (isManager) params.coachId = coachId.value
  return params
})

async function loadPreview() {
  if (!period.value) {
    ElMessage.warning('请选择月份')
    return
  }
  try {
    const data = await previewCommission(queryParams.value)
    preview.coachId = data.coachId
    preview.rows = data.rows || []
    preview.total = data.total
    preview.salesCommission = data.salesCommission
    preview.teachingCommission = data.teachingCommission
    preview.cloudTraceId = data.cloudTraceId
    preview.period = data.period
    preview.editable = data.editable
  } catch (e) {
    preview.rows = []
    preview.total = '0.00'
    preview.salesCommission = '0.00'
    preview.teachingCommission = '0.00'
  }
}

async function exportCsv() {
  exporting.value = true
  try {
    const blob = await exportCommission({
      coachId: coachId.value,
      period: period.value
    })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `commission-${coachId.value}-${period.value}.csv`
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    URL.revokeObjectURL(url)
    ElMessage.success('CSV 已开始下载')
  } finally {
    exporting.value = false
  }
}

onMounted(async () => {
  await loadCoachOptions(true)
  await loadPreview()
})
</script>

<style scoped>
.filter-card {
  margin-bottom: 16px;
}
.summary-card {
  text-align: left;
}
.summary-label {
  font-size: 13px;
  color: #909399;
}
.summary-value {
  margin-top: 6px;
  font-size: 32px;
  font-weight: 700;
  color: #409eff;
}
.summary-desc {
  margin-top: 14px;
}
.summary-tip {
  margin-top: 14px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.total-row {
  margin-top: 12px;
  text-align: right;
  font-size: 15px;
}
</style>
