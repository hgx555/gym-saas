<template>
  <div>
    <PageHeader
      title="储值卡充值"
      description="只支持储值卡（VALUE）充值；每笔充值写入余额流水，与入场核销的消费流水共用一张表。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="9">
        <el-card shadow="never">
          <template #header><b>充值</b></template>
          <el-form label-position="top">
            <el-form-item label="卡号">
              <el-input v-model="cardNo" placeholder="如 MK0001" @keyup.enter="loadLedger" />
            </el-form-item>
            <el-form-item label="充值金额（元）">
              <el-input-number v-model="amount" :min="0.01" :max="50000" :precision="2" :step="100" style="width: 100%" />
            </el-form-item>
            <el-form-item label="备注">
              <el-input v-model="remark" placeholder="如：现金充值 / 微信转账" />
            </el-form-item>
            <el-button type="primary" :loading="submitting" @click="submit">确认充值</el-button>
          </el-form>

          <el-alert
            v-if="lastResult"
            class="tip"
            type="success"
            :closable="false"
            show-icon
            :title="`充值成功：${lastResult.balanceBefore} → ${lastResult.balanceAfter}`"
          />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="15">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>余额流水{{ cardNo ? '：' + cardNo : '' }}</b>
              <el-button link type="primary" @click="loadLedger">查询</el-button>
            </div>
          </template>
          <el-table :data="rows" size="small" stripe empty-text="暂无流水">
            <el-table-column label="时间" width="165">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="类型" width="90">
              <template #default="{ row }">
                <el-tag :type="row.type === 'RECHARGE' ? 'success' : (row.type === 'FORFEIT' ? 'danger' : 'warning')" size="small">
                  {{ balanceTypeLabel(row.type) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="变动" width="110" align="right">
              <template #default="{ row }">{{ formatAmount(row.changeAmount, true) }}</template>
            </el-table-column>
            <el-table-column label="余额" width="110" align="right">
              <template #default="{ row }">{{ formatAmount(row.balanceAfter) }}</template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="130" show-overflow-tooltip />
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
import { cardLedger, rechargeCard } from '../../api/recharge'
import { onCardChanged } from '../../utils/events'
import { balanceTypeLabel, formatDateTime } from '../../utils/format'

const cardNo = ref('')
const amount = ref(500)
const remark = ref('')
const rows = ref([])
const submitting = ref(false)
const lastResult = ref(null)

function formatAmount(v, signed = false) {
  if (v === null || v === undefined) return '—'
  const n = Number(v)
  const text = n.toFixed(2)
  return signed && n > 0 ? '+' + text : text
}

async function submit() {
  if (!cardNo.value) {
    ElMessage.warning('请输入卡号')
    return
  }
  submitting.value = true
  try {
    lastResult.value = await rechargeCard(cardNo.value, amount.value, remark.value)
    ElMessage.success('充值成功')
    remark.value = ''
    await loadLedger()
  } finally {
    submitting.value = false
  }
}

async function loadLedger() {
  if (!cardNo.value) return
  try {
    rows.value = (await cardLedger(cardNo.value)) || []
  } catch (e) {
    rows.value = []
  }
}

let offCard = null
onMounted(() => {
  offCard = onCardChanged(loadLedger)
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
