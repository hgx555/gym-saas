<template>
  <div>
    <PageHeader
      title="停业公告"
      description="发布后系统自动：关闭该区间内全部教练的时段 → 取消已约课程并退回课时 → 给全体会员与教练发通知；停业期间禁止预约、发时段与核销。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header><b>发布停业</b></template>
          <el-form label-position="top">
            <el-form-item label="停业日期">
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
              <el-input v-model="reason" type="textarea" :rows="2" placeholder="如：设备检修、法定节假日" />
            </el-form-item>
            <el-button type="danger" :loading="submitting" @click="publish">发布公告</el-button>
            <span class="hint">单次不超过 60 天，不能与生效中的停业区间重叠</span>
          </el-form>

          <el-alert
            v-if="lastResult"
            class="tip"
            type="success"
            :closable="false"
            show-icon
            :title="`已发布：关闭 ${lastResult.closedSlots} 个时段，取消 ${lastResult.cancelledBookings} 笔预约，通知会员 ${lastResult.notifiedMembers} 人、教练 ${lastResult.notifiedCoaches} 人`"
          />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>停业记录</b>
              <div class="header-right">
                <el-switch v-model="restoreSlots" active-text="撤销时恢复时段" />
                <el-button link type="primary" @click="load">刷新</el-button>
              </div>
            </div>
          </template>
          <el-table :data="rows" size="small" stripe empty-text="暂无停业记录">
            <el-table-column label="区间" min-width="180">
              <template #default="{ row }">{{ row.startDate }} ~ {{ row.endDate }}</template>
            </el-table-column>
            <el-table-column prop="reason" label="原因" min-width="140" show-overflow-tooltip />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.status === 'ACTIVE' ? 'danger' : 'info'" size="small">
                  {{ row.status === 'ACTIVE' ? '生效中' : '已撤销' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="110" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-if="row.status === 'ACTIVE'"
                  size="small"
                  plain
                  type="warning"
                  @click="cancel(row)"
                >撤销</el-button>
                <span v-else class="hint">—</span>
              </template>
            </el-table-column>
          </el-table>
          <div class="hint mt">
            撤销只把公告置为失效；勾选「撤销时恢复时段」会把这批被关闭的时段重新开放，
            但**已取消的预约不会恢复**（课时已退回，会员需重新预约）。
            仍处于其它停业、或教练已批准请假的时段会被跳过。
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { cancelClosure, listClosures, publishClosure } from '../../api/store'

const rows = ref([])
const range = ref([])
const reason = ref('')
const submitting = ref(false)
const lastResult = ref(null)
const restoreSlots = ref(true)

async function load() {
  try {
    rows.value = (await listClosures()) || []
  } catch (e) {
    rows.value = []
  }
}

async function publish() {
  if (!range.value || range.value.length !== 2) {
    ElMessage.warning('请选择停业日期')
    return
  }
  await ElMessageBox.confirm(
    `确认 ${range.value[0]} ~ ${range.value[1]} 停业？系统会取消该区间内的全部预约并退回课时。`,
    '发布停业公告',
    { type: 'warning' }
  )
  submitting.value = true
  try {
    lastResult.value = await publishClosure({
      startDate: range.value[0],
      endDate: range.value[1],
      reason: reason.value
    })
    ElMessage.success('已发布')
    range.value = []
    reason.value = ''
    await load()
  } finally {
    submitting.value = false
  }
}

async function cancel(row) {
  await ElMessageBox.confirm(
    restoreSlots.value
      ? '撤销后公告失效，并尝试恢复被关闭的时段（已取消的预约不会恢复），确认？'
      : '撤销后公告失效，被关闭的时段保持关闭，确认？',
    '撤销停业',
    { type: 'warning' }
  )
  const result = await cancelClosure(row.id, restoreSlots.value)
  ElMessage.success(`已撤销，恢复时段 ${result.restoredSlots} 个，跳过 ${result.skippedSlots} 个`)
  await load()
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
  color: #909399;
  font-size: 12px;
}
.tip {
  margin-top: 12px;
}
.mt {
  margin-top: 8px;
}
</style>
