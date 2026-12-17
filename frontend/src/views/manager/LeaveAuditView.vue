<template>
  <div>
    <PageHeader
      title="请假审批"
      description="批准后系统自动完成三件事：关闭该教练区间内的时段、取消已约课程并退回课时、给受影响会员发通知。"
    >
      <template #actions>
        <el-button link type="primary" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <b>待审批（{{ rows.length }}）</b>
          <el-tag v-if="rows.length" type="warning">需要处理</el-tag>
          <el-tag v-else type="success">已处理完</el-tag>
        </div>
      </template>

      <el-table :data="rows" size="small" stripe empty-text="暂无待审批的请假申请">
        <el-table-column label="单号" width="80">
          <template #default="{ row }">{{ row.leave.id }}</template>
        </el-table-column>
        <el-table-column label="教练" width="140">
          <template #default="{ row }">{{ row.coachName }}（{{ row.coachNo }}）</template>
        </el-table-column>
        <el-table-column label="请假区间" min-width="190">
          <template #default="{ row }">{{ row.leave.startDate }} ~ {{ row.leave.endDate }}</template>
        </el-table-column>
        <el-table-column label="原因" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.leave.reason }}</template>
        </el-table-column>
        <el-table-column label="申请时间" width="160">
          <template #default="{ row }">{{ formatDateTime(row.leave.appliedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="approve(row)">批准</el-button>
            <el-button size="small" type="danger" plain @click="reject(row)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card v-if="lastResult" shadow="never" class="mt">
      <template #header><b>上次批准的结果</b></template>
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="关闭时段">{{ lastResult.closedSlots }} 个</el-descriptions-item>
        <el-descriptions-item label="取消预约">{{ lastResult.cancelledBookings }} 笔</el-descriptions-item>
      </el-descriptions>
      <el-table v-if="lastResult.affected?.length" :data="lastResult.affected" size="small" class="mt">
        <el-table-column prop="bookingId" label="预约号" width="100" />
        <el-table-column prop="memberId" label="会员" width="100" />
        <el-table-column prop="classStartAt" label="原开课时间" />
      </el-table>
      <div class="hint">已自动退回课时，并给对应会员发送了站内通知。</div>
    </el-card>

    <el-card shadow="never" class="mt">
      <template #header>
        <div class="card-header">
          <b>请假记录（含已审批）</b>
          <el-button link type="primary" @click="load">刷新</el-button>
        </div>
      </template>
      <el-table :data="historyRows" size="small" stripe empty-text="暂无请假记录">
        <el-table-column label="单号" width="80">
          <template #default="{ row }">{{ row.leave.id }}</template>
        </el-table-column>
        <el-table-column label="教练" width="140">
          <template #default="{ row }">{{ row.coachName }}（{{ row.coachNo }}）</template>
        </el-table-column>
        <el-table-column label="请假区间" min-width="190">
          <template #default="{ row }">{{ row.leave.startDate }} ~ {{ row.leave.endDate }}</template>
        </el-table-column>
        <el-table-column label="原因" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.leave.reason || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.leave.status === 'APPROVED' ? 'success' : (row.leave.status === 'PENDING' ? 'warning' : 'danger')" size="small">
              {{ leaveStatusLabel(row.leave.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="驳回原因" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.leave.rejectReason || '—' }}</template>
        </el-table-column>
        <el-table-column label="申请时间" width="160">
          <template #default="{ row }">{{ formatDateTime(row.leave.appliedAt) }}</template>
        </el-table-column>
        <el-table-column label="审批时间" width="160">
          <template #default="{ row }">{{ formatDateTime(row.leave.approvedAt) }}</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { approveLeave, listLeaveHistory, listPendingLeaves, rejectLeave } from '../../api/leave'
import { formatDateTime, leaveStatusLabel } from '../../utils/format'

const rows = ref([])
const historyRows = ref([])
const lastResult = ref(null)
const busy = ref(false)

async function load() {
  try {
    const [pending, history] = await Promise.all([
      listPendingLeaves(),
      listLeaveHistory()
    ])
    rows.value = pending || []
    historyRows.value = history || []
  } catch (e) {
    rows.value = []
    historyRows.value = []
  }
}

async function approve(row) {
  busy.value = true
  try {
    const result = await approveLeave(row.leave.id)
    lastResult.value = result
    ElMessage.success(`已批准：关闭 ${result.closedSlots} 个时段，取消 ${result.cancelledBookings} 笔预约`)
    await load()
  } finally {
    busy.value = false
  }
}

async function reject(row) {
  const { value } = await ElMessageBox.prompt('请填写驳回原因', '驳回请假申请', {
    inputValue: '当日人手不足，请改期'
  })
  busy.value = true
  try {
    await rejectLeave(row.leave.id, value)
    ElMessage.success('已驳回')
    await load()
  } finally {
    busy.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.mt {
  margin-top: 16px;
}
.hint {
  margin-top: 8px;
  color: #909399;
  font-size: 12px;
}
</style>
