<template>
  <div>
    <PageHeader
      title="审计日志"
      description="关键写操作留痕：操作人、对象、变更前后内容、请求追踪号；只追加，不提供修改与删除入口。"
    >
      <template #actions>
        <el-tag type="info">店长只读</el-tag>
      </template>
    </PageHeader>

    <el-card shadow="never" class="filter-card">
      <el-form inline>
        <el-form-item label="动作">
          <el-select v-model="filters.action" clearable filterable placeholder="全部动作" style="width: 190px">
            <el-option v-for="item in actionOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="对象类型">
          <el-select v-model="filters.objectType" clearable filterable placeholder="全部对象" style="width: 170px">
            <el-option v-for="item in objectOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="load">查询</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <b>日志列表</b>
          <el-button link type="primary" @click="load">刷新</el-button>
        </div>
      </template>

      <el-table :data="logs" size="small" stripe empty-text="暂无审计日志">
        <el-table-column label="时间" width="165">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作人" width="140">
          <template #default="{ row }">
            {{ row.actorId ? `用户 ${row.actorId}` : '系统' }}（{{ row.actorRole ? roleLabel(row.actorRole) : (row.actorId ? '历史账号' : '系统') }}）
          </template>
        </el-table-column>
        <el-table-column label="动作" width="150">
          <template #default="{ row }">{{ auditActionLabel(row.action) }}</template>
        </el-table-column>
        <el-table-column label="对象类型" width="140">
          <template #default="{ row }">{{ auditObjectTypeLabel(row.objectType) }}</template>
        </el-table-column>
        <el-table-column prop="objectId" label="对象 ID" width="100" />
        <el-table-column label="变更前" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">{{ auditDetailLabel(row.beforeJson) }}</template>
        </el-table-column>
        <el-table-column label="变更后" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">{{ auditDetailLabel(row.afterJson) }}</template>
        </el-table-column>
        <el-table-column prop="traceId" label="请求追踪号" min-width="160" show-overflow-tooltip />
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import PageHeader from '../../components/PageHeader.vue'
import { listAuditLogs } from '../../api/audit'
import {
  auditActionLabel,
  auditDetailLabel,
  auditObjectTypeLabel,
  formatDateTime,
  roleLabel
} from '../../utils/format'

const logs = ref([])
const filters = reactive({
  action: '',
  objectType: ''
})

const actionOptions = [
  'MEMBER_CREATE', 'CARD_ISSUE', 'CHECKIN', 'CONFIG_UPDATE', 'CLOCK_SWITCH',
  'SLOT_PUBLISH', 'SLOT_CANCEL', 'BOOKING_CREATE', 'BOOKING_CANCEL', 'COACH_LEVEL_UPDATE',
  'BODYTEST_CREATE', 'BODYTEST_REVISE',
  'FREEZE_APPLY', 'FREEZE_APPROVE', 'FREEZE_REJECT', 'FREEZE_UNFREEZE', 'FREEZE_EXPIRE',
  'CARD_REFUND_APPROVE', 'CARD_REFUND_REJECT', 'CARD_REPORT_LOSS', 'CARD_REPLACE', 'CARD_RECHARGE',
  'COURSE_PURCHASE',
  'ATTENDANCE_SETTLED', 'ATTENDANCE_COACH_ABSENT', 'ATTENDANCE_FORCE_CANCEL', 'ACCOUNT_CANCEL',
  'SALARY_GENERATE', 'SALARY_LOCK', 'SALARY_DEDUCTION',
  'COACH_LEAVE_APPLY', 'COACH_LEAVE_APPROVE', 'COACH_LEAVE_REJECT',
  'STORE_CLOSURE_PUBLISH', 'STORE_CLOSURE_CANCEL'
].map((value) => ({ value, label: auditActionLabel(value) }))

const objectOptions = [
  'member', 'coach', 'member_card', 'checkin_record', 'freeze_request', 'card_refund',
  'course_purchase', 'coach_slot', 'salary_slip', 'sys_config', 'gym_clock', 'coach_leave', 'store_closure',
  'booking', 'commission', 'fitness_assessment'
].map((value) => ({ value, label: auditObjectTypeLabel(value) }))

async function load() {
  const params = {}
  if (filters.action.trim()) params.action = filters.action.trim()
  if (filters.objectType.trim()) params.objectType = filters.objectType.trim()

  try {
    const page = await listAuditLogs(params)
    logs.value = page.items || []
  } catch (e) {
    logs.value = []
  }
}

onMounted(load)
</script>

<style scoped>
.filter-card {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
