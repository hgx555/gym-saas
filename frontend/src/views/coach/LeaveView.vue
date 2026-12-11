<template>
  <div>
    <PageHeader
      title="我的请假"
      description="提交请假后由店长审批；批准后该日期内的时段会被关闭，已预约的会员自动取消并退回课时，同时收到通知。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header><b>提交申请</b></template>
          <el-form label-position="top">
            <el-form-item label="请假日期">
              <el-date-picker
                v-model="range"
                type="daterange"
                value-format="YYYY-MM-DD"
                start-placeholder="开始日期"
                end-placeholder="结束日期"
                style="width: 100%"
              />
            </el-form-item>
            <el-form-item label="原因">
              <el-input v-model="reason" type="textarea" :rows="2" placeholder="如：家中有事" />
            </el-form-item>
            <el-button type="primary" :loading="submitting" @click="submit">提交</el-button>
            <span class="hint">单次不超过 30 天，不能与已有请假区间重叠</span>
          </el-form>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>我的请假记录</b>
              <el-button link type="primary" @click="load">刷新</el-button>
            </div>
          </template>
          <el-table :data="rows" size="small" stripe empty-text="暂无请假记录">
            <el-table-column label="区间" min-width="180">
              <template #default="{ row }">{{ row.startDate }} ~ {{ row.endDate }}</template>
            </el-table-column>
            <el-table-column prop="reason" label="原因" min-width="120" show-overflow-tooltip />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="statusType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="申请时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.appliedAt) }}</template>
            </el-table-column>
            <el-table-column prop="rejectReason" label="驳回原因" min-width="120" show-overflow-tooltip />
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { useUserStore } from '../../stores/user'
import { applyLeave, listLeaves } from '../../api/leave'
import { formatDateTime } from '../../utils/format'

const userStore = useUserStore()
const rows = ref([])
const range = ref([])
const reason = ref('')
const submitting = ref(false)

function statusLabel(s) {
  return { PENDING: '待审批', APPROVED: '已批准', REJECTED: '已驳回' }[s] || s
}

function statusType(s) {
  return { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' }[s] || 'info'
}

async function load() {
  try {
    rows.value = (await listLeaves(userStore.user?.coachId)) || []
  } catch (e) {
    rows.value = []
  }
}

async function submit() {
  if (!range.value || range.value.length !== 2) {
    ElMessage.warning('请选择请假日期')
    return
  }
  submitting.value = true
  try {
    await applyLeave({
      coachId: userStore.user?.coachId,
      startDate: range.value[0],
      endDate: range.value[1],
      reason: reason.value
    })
    ElMessage.success('已提交，等待店长审批')
    range.value = []
    reason.value = ''
    await load()
  } finally {
    submitting.value = false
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
.hint {
  margin-left: 12px;
  color: #909399;
  font-size: 12px;
}
</style>
