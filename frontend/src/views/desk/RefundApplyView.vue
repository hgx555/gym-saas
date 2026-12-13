<template>
  <div>
    <PageHeader
      title="退卡退费"
      description="会员本人或前台可为储值卡（退余额）、次卡（剩余次数×单次价）提交退卡申请，由店长审批；批准后卡置 REFUNDED 并写退款流水。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="9">
        <el-card shadow="never">
          <template #header><b>提交退卡申请</b></template>
          <el-form label-position="top">
            <el-form-item label="卡号">
              <el-input v-model="cardNo" placeholder="如 MK0001" />
            </el-form-item>
            <el-form-item label="退卡原因">
              <el-input v-model="reason" type="textarea" :rows="2" placeholder="如：搬家不再来" />
            </el-form-item>
            <el-button type="danger" :loading="submitting" @click="submit">提交申请</el-button>
          </el-form>
          <el-alert v-if="lastResult" class="tip" type="success" :closable="false" show-icon
                    :title="`已提交：${lastResult.type === 'BALANCE' ? '退余额' : '退次数'}，预计退款 ${lastResult.refundAmount} 元`" />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="15">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>退卡记录</b>
              <el-button link type="primary" @click="load">刷新</el-button>
            </div>
          </template>
          <el-table :data="rows" size="small" stripe empty-text="暂无退卡记录">
            <el-table-column prop="id" label="单号" width="70" />
            <el-table-column prop="memberId" label="会员" width="80" />
            <el-table-column label="类型" width="90">
              <template #default="{ row }">{{ row.type === 'BALANCE' ? '退余额' : '退次数' }}</template>
            </el-table-column>
            <el-table-column label="退款金额" width="110" align="right">
              <template #default="{ row }">{{ Number(row.refundAmount).toFixed(2) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.status === 'APPROVED' ? 'success' : row.status === 'REJECTED' ? 'danger' : 'warning'" size="small">
                  {{ row.status === 'APPROVED' ? '已批准' : row.status === 'REJECTED' ? '已驳回' : '待审批' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="reason" label="申请原因" min-width="120" show-overflow-tooltip />
            <el-table-column prop="rejectReason" label="驳回原因" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.rejectReason || '—' }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { applyRefund, listRefunds } from '../../api/refund'
import { onCardChanged } from '../../utils/events'

const cardNo = ref('')
const reason = ref('')
const rows = ref([])
const submitting = ref(false)
const lastResult = ref(null)

async function load() {
  try {
    rows.value = (await listRefunds()) || []
  } catch (e) {
    rows.value = []
  }
}

async function submit() {
  if (!cardNo.value) {
    ElMessage.warning('请输入卡号')
    return
  }
  submitting.value = true
  try {
    lastResult.value = await applyRefund(cardNo.value, reason.value)
    ElMessage.success('已提交，等待店长审批')
    await load()
  } finally {
    submitting.value = false
  }
}

let offCard = null
onMounted(() => {
  load()
  offCard = onCardChanged(load)
})
onBeforeUnmount(() => {
  if (offCard) offCard()
})
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.tip {
  margin-top: 12px;
}
</style>
