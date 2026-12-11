<template>
  <div>
    <PageHeader
      title="退卡审批"
      description="批准后：卡状态置 REFUNDED、余额/次数清零、写一条 REFUND 退款流水；驳回只记原因。"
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
      <el-table :data="rows" size="small" stripe empty-text="暂无待审批的退卡申请">
        <el-table-column label="单号" width="70">
          <template #default="{ row }">{{ row.refund.id }}</template>
        </el-table-column>
        <el-table-column prop="cardNo" label="卡号" width="110" />
        <el-table-column label="卡类型" width="90">
          <template #default="{ row }">{{ row.category === 'VALUE' ? '储值卡' : row.category === 'TIMES' ? '次卡' : row.category }}</template>
        </el-table-column>
        <el-table-column label="退款金额" width="110" align="right">
          <template #default="{ row }">{{ Number(row.refund.refundAmount).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column prop="refund.reason" label="原因" min-width="140" show-overflow-tooltip />
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="approve(row)">批准</el-button>
            <el-button size="small" type="danger" plain @click="reject(row)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-alert v-if="lastResult" class="tip" type="success" :closable="false" show-icon
              :title="`已批准：卡 ${lastResult.cardNo} 退款 ${lastResult.refundAmount} 元，卡已作废并写入退款流水`" />
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { approveRefund, listPendingRefunds, rejectRefund } from '../../api/refund'

const rows = ref([])
const lastResult = ref(null)

async function load() {
  try {
    rows.value = (await listPendingRefunds()) || []
  } catch (e) {
    rows.value = []
  }
}

async function approve(row) {
  await ElMessageBox.confirm(
    `确认批准退卡？卡 ${row.cardNo} 将被作废，退款 ${Number(row.refund.refundAmount).toFixed(2)} 元。`,
    '批准退卡',
    { type: 'warning' }
  )
  lastResult.value = await approveRefund(row.refund.id)
  ElMessage.success('已批准')
  await load()
}

async function reject(row) {
  const { value } = await ElMessageBox.prompt('请填写驳回原因', '驳回退卡申请', {
    inputValue: '不符合退卡条件'
  })
  await rejectRefund(row.refund.id, value)
  ElMessage.success('已驳回')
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
.tip {
  margin-top: 16px;
}
</style>
