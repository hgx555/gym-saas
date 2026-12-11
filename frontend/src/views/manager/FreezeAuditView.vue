<template>
  <div>
    <PageHeader
      title="冻结审批"
      description="会员提交冻结申请后为 PENDING，到期日不变；店长批准才顺延。已批准的冻结可提前解冻，只顺延实际冻结天数。"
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
        <el-table-column prop="memberCardId" label="会员卡" width="90" />
        <el-table-column prop="memberId" label="会员" width="80" />
        <el-table-column label="冻结区间" min-width="190">
          <template #default="{ row }">{{ row.startDate }} ~ {{ row.endDate }}</template>
        </el-table-column>
        <el-table-column prop="days" label="天数" width="70" />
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
      <template #header><b>提前解冻</b></template>
      <el-form inline>
        <el-form-item label="冻结单号">
          <el-input-number v-model="unfreezeId" :min="1" :step="1" style="width: 160px" />
        </el-form-item>
        <el-form-item>
          <el-button type="warning" :loading="busy" @click="doUnfreeze">解冻</el-button>
        </el-form-item>
        <el-form-item>
          <span class="hint">只顺延「实际冻结天数」，剩余天数退回到期日</span>
        </el-form-item>
      </el-form>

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
import { approveFreeze, listPendingFreezes, rejectFreeze, unfreeze } from '../../api/freeze'
import { formatDateTime } from '../../utils/format'

const rows = ref([])
const unfreezeId = ref(null)
const busy = ref(false)
const lastResult = ref('')

async function load() {
  try {
    const list = await listPendingFreezes()
    rows.value = list || []
  } catch (e) {
    rows.value = []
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

async function doUnfreeze() {
  if (!unfreezeId.value) {
    ElMessage.warning('请填写冻结单号')
    return
  }
  busy.value = true
  try {
    const result = await unfreeze(unfreezeId.value)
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
.hint {
  color: #909399;
  font-size: 12px;
}
.tip {
  margin-top: 8px;
}
</style>
