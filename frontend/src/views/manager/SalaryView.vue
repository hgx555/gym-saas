<template>
  <div>
    <PageHeader
      title="工资结算单"
      description="按任务书口径汇总销售提成与上课提成，生成草稿；锁定后再次生成不会覆盖。提成合计不含底薪。"
    >
      <template #actions>
        <el-input v-model="period" placeholder="2026-12" style="width: 120px" />
        <el-button type="primary" :loading="busy" @click="generate">生成/刷新</el-button>
        <el-button :loading="busy" @click="download">导出 CSV</el-button>
      </template>
    </PageHeader>

    <el-alert v-if="lastGen" class="tip" type="success" :closable="false" show-icon
              :title="`${lastGen.period}：新建 ${lastGen.created}、刷新 ${lastGen.updated}、跳过已锁定 ${lastGen.skipped}，合计 ${lastGen.totalAmount} 元`" />

    <el-card shadow="never">
      <el-table :data="rows" size="small" stripe empty-text="该期间还没有工资单（先办卡/上课产生提成）">
        <el-table-column prop="coachNo" label="工号" width="90" />
        <el-table-column prop="coachName" label="教练" width="120" />
        <el-table-column label="销售基数" width="120" align="right">
          <template #default="{ row }">{{ money(row.slip.salesBase) }}</template>
        </el-table-column>
        <el-table-column label="销售提成" width="120" align="right">
          <template #default="{ row }">{{ money(row.slip.salesCommission) }}</template>
        </el-table-column>
        <el-table-column label="上课提成" width="120" align="right">
          <template #default="{ row }">{{ money(row.slip.teachingCommission) }}</template>
        </el-table-column>
        <el-table-column label="扣款" width="100" align="right">
          <template #default="{ row }">{{ money(row.slip.deduction) }}</template>
        </el-table-column>
        <el-table-column label="扣款原因" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.slip.deductionReason || '—' }}</template>
        </el-table-column>
        <el-table-column label="提成合计" width="120" align="right">
          <template #default="{ row }"><b>{{ money(row.slip.total) }}</b></template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.slip.status === 'LOCKED' ? 'success' : 'info'" size="small">
              {{ row.slip.status === 'LOCKED' ? '已锁定' : '草稿' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <template v-if="row.slip.status === 'DRAFT'">
              <el-button size="small" @click="editDeduction(row)">调整扣款</el-button>
              <el-button size="small" type="primary" @click="lock(row)">锁定</el-button>
            </template>
            <span v-else class="hint">—</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { adjustDeduction, generateSalary, listSalary, lockSalary, salaryBlob } from '../../api/salary'

const period = ref('2026-12')
const rows = ref([])
const busy = ref(false)
const lastGen = ref(null)

function money(v) {
  return Number(v ?? 0).toFixed(2)
}

async function load() {
  try {
    rows.value = (await listSalary(period.value)) || []
  } catch (e) {
    rows.value = []
  }
}

async function generate() {
  busy.value = true
  try {
    lastGen.value = await generateSalary(period.value)
    ElMessage.success('已生成')
    await load()
  } finally {
    busy.value = false
  }
}

async function editDeduction(row) {
  try {
    const amountResult = await ElMessageBox.prompt(
      `当前扣款 ${money(row.slip.deduction)} 元，请输入新的扣款金额（不小于 0）`,
      '调整扣款',
      {
        inputPattern: /^\d+(\.\d{1,2})?$/,
        inputErrorMessage: '请输入不小于 0 的金额，最多两位小数',
        inputValue: String(row.slip.deduction ?? 0)
      }
    )
    const reasonResult = await ElMessageBox.prompt(
      '请填写扣款原因（会写入审计日志）',
      '扣款原因',
      { inputValue: '店长调整' }
    )
    await adjustDeduction(row.slip.id, Number(amountResult.value), reasonResult.value)
    ElMessage.success('扣款已更新')
    await load()
  } catch (e) {
    // 用户取消
  }
}

async function lock(row) {
  await ElMessageBox.confirm('锁定后该工资单不能再刷新，确认？', '锁定工资单', { type: 'warning' })
  await lockSalary(row.slip.id)
  ElMessage.success('已锁定')
  await load()
}

async function download() {
  const blob = await salaryBlob(period.value)
  const url = window.URL.createObjectURL(new Blob([blob], { type: 'text/csv;charset=utf-8' }))
  const a = document.createElement('a')
  a.href = url
  a.download = `salary-${period.value}.csv`
  a.click()
  window.URL.revokeObjectURL(url)
}

onMounted(load)
</script>

<style scoped>
.tip {
  margin-bottom: 12px;
}
.hint {
  color: #c0c4cc;
}
</style>
