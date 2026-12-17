<template>
  <div>
    <PageHeader title="我的工资单" description="按月查看销售提成、上课提成与应发合计（只读，由店长生成）。" />

    <el-input v-model="period" placeholder="2026-12" style="width: 120px; margin-bottom: 12px" />
    <el-button link type="primary" @click="load">查询</el-button>

    <el-alert
      v-if="deductionRows.length"
      class="tip"
      type="warning"
      :closable="false"
      show-icon
      :title="`您有工资扣款：${deductionRows.map((r) => `${r.period} 扣款 ${money(r.deduction)} 元（${r.deductionReason || '未填写原因'}）`).join('；')}`"
    />

    <el-card shadow="never">
      <el-table :data="rows" size="small" stripe empty-text="该期间暂无工资单">
        <el-table-column prop="period" label="期间" width="100" />
        <el-table-column label="销售基数" width="120" align="right">
          <template #default="{ row }">{{ money(row.salesBase) }}</template>
        </el-table-column>
        <el-table-column label="销售提成" width="120" align="right">
          <template #default="{ row }">{{ money(row.salesCommission) }}</template>
        </el-table-column>
        <el-table-column label="上课提成" width="120" align="right">
          <template #default="{ row }">{{ money(row.teachingCommission) }}</template>
        </el-table-column>
        <el-table-column label="扣款" width="100" align="right">
          <template #default="{ row }">{{ money(row.deduction) }}</template>
        </el-table-column>
        <el-table-column label="扣款原因" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.deductionReason || '—' }}</template>
        </el-table-column>
        <el-table-column label="应发合计" width="120" align="right">
          <template #default="{ row }"><b>{{ money(row.total) }}</b></template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 'LOCKED' ? 'success' : 'info'" size="small">
              {{ row.status === 'LOCKED' ? '已锁定' : '草稿' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHeader from '../../components/PageHeader.vue'
import { mySalary } from '../../api/salary'

const period = ref('2026-12')
const rows = ref([])
const deductionRows = computed(() => rows.value.filter((r) => Number(r.deduction) > 0))

function money(v) {
  return Number(v ?? 0).toFixed(2)
}

async function load() {
  try {
    rows.value = (await mySalary(period.value)) || []
  } catch (e) {
    rows.value = []
  }
}

onMounted(load)
</script>

<style scoped>
.tip {
  margin-bottom: 12px;
}
</style>
