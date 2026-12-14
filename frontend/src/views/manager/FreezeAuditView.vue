<template>
  <div>
    <PageHeader
      title="冻结审批"
      description="会员提交会籍冻结申请后进入待审批，到期日不变；店长批准才顺延全部有效卡。已批准的冻结可提前解冻，只顺延实际冻结天数。"
    >
      <template #actions>
        <el-button link type="primary" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <b>待审批（{{ rows.length }}）</b>
          <el-tag type="warning" v-if="rows.length">需要处理</el-tag>
          <el-tag type="success" v-else>已处理完</el-tag>
        </div>
      </template>

      <el-table :data="rows" size="small" stripe empty-text="暂无待审批的冻结申请">
        <el-table-column prop="id" label="单号" width="80" />
        <el-table-column prop="memberId" label="会员" width="80" />
        <el-table-column label="冻结区间" min-width="190">
          <template #default="{ row }">{{ row.startDate }} ~ {{ row.endDate }}</template>
        </el-table-column>
        <el-table-column prop="days" label="天数" width="70" />
        <el-table-column prop="reason" label="申请原因" min-width="130" show-overflow-tooltip />
        <el-table-column label="申请时间" width="165">
          <template #default="{ row }">{{ formatDateTime(row.appliedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="approve(row)">批准</el-button>
            <el-button size="small" type="danger" plain @click="reject(row)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card shadow="never" class="mt">
      <template #header>
        <div class="card-header">
          <b>已批准的冻结（可提前解冻）</b>
          <el-button link type="primary" @click="load">刷新</el-button>
        </div>
      </template>

      <el-table :data="activeRows" size="small" stripe empty-text="暂无已批准且未结束的冻结">
        <el-table-column prop="id" label="单号" width="80" />
        <el-table-column prop="memberId" label="会员" width="80" />
        <el-table-column label="冻结区间" min-width="190">
          <template #default="{ row }">{{ row.startDate }} ~ {{ row.endDate }}</template>
        </el-table-column>
        <el-table-column prop="days" label="天数" width="70" />
        <el-table-column prop="reason" label="申请原因" min-width="130" show-overflow-tooltip />
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="warning" :loading="busy" @click="doUnfreeze(row)">
              提前解冻
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-alert
        v-if="lastResult"
        class="tip"
        type="success"
        :closable="false"
        show-icon
        :title="lastResult"
      />
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { approveFreeze, listActiveFreezes, listPendingFreezes, rejectFreeze, unfreeze } from '../../api/freeze'
import { formatDateTime } from '../../utils/format'

const rows = ref([])
const activeRows = ref([])
const busy = ref(false)
const lastResult = ref('')

async function load() {
  try {
    const [pending, active] = await Promise.all([
      listPendingFreezes(),
      listActiveFreezes()
    ])
    rows.value = pending || []
    activeRows.value = active || []
  } catch (e) {
    rows.value = []
    activeRows.value = []
  }
}

async function approve(row) {
  busy.value = true
  try {
    const result = await approveFreeze(row.id)
    ElMessage.success(`已批准：到期日 ${result.oldExpireDate} → ${result.newExpireDate}`)
    await load()
  } finally {
    busy.value = false
  }
}

async function reject(row) {
  const { value } = await ElMessageBox.prompt('请填写驳回原因', '驳回冻结申请', {
    inputPlaceholder: '如：与已有冻结区间冲突',
    inputValue: '店长驳回'
  })
  busy.value = true
  try {
    await rejectFreeze(row.id, value)
    ElMessage.success('已驳回')
    await load()
  } finally {
    busy.value = false
  }
}

async function doUnfreeze(row) {
  try {
    await ElMessageBox.confirm(
      `确定提前解冻冻结单 #${row.id}（${row.startDate} ~ ${row.endDate}）吗？只按实际冻结天数顺延到期日。`,
      '提前解冻',
      { type: 'warning', confirmButtonText: '解冻', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
  busy.value = true
  try {
    const result = await unfreeze(row.id)
    lastResult.value = `已解冻：实际冻结 ${result.days} 天，到期日 ${result.oldExpireDate} → ${result.newExpireDate}`
    ElMessage.success('解冻成功')
    await load()
  } finally {
    busy.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.mt {
  margin-top: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.tip {
  margin-top: 8px;
}
</style>
