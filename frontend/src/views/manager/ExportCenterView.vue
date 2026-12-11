<template>
  <div>
    <PageHeader title="报表导出" description="一键导出各类报表，CSV 带 BOM，Excel 双击不乱码。" />

    <el-card shadow="never">
      <el-row :gutter="12">
        <el-col v-for="item in kinds" :key="item.key" :xs="24" :sm="12" :md="8">
          <div class="export-item">
            <div>
              <div class="export-title">{{ item.title }}</div>
              <div class="export-desc">{{ item.desc }}</div>
            </div>
            <el-button size="small" type="primary" plain :loading="loading === item.key" @click="download(item)">
              导出
            </el-button>
          </div>
        </el-col>
      </el-row>
    </el-card>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { exportCsv } from '../../api/export'

const loading = ref('')
const kinds = [
  { key: 'members', title: '会员名单', desc: '会员号、姓名、手机号、注册时间' },
  { key: 'checkins', title: '入场核销', desc: '核销时间、消耗类型、金额、余额变化' },
  { key: 'bookings', title: '预约记录', desc: '预约号、状态、开课时间、取消原因' },
  { key: 'freezes', title: '会籍冻结', desc: '冻结区间、天数、状态与审批人' },
  { key: 'leaves', title: '教练请假', desc: '请假区间、状态、原因与审批人' },
  { key: 'closures', title: '门店停业', desc: '停业区间、状态、发布人' },
  { key: 'ledger', title: '余额流水', desc: '充值/消费/退款，含变动前后余额' },
  { key: 'refunds', title: '退卡退费', desc: '退卡单、退款金额与状态' }
]

async function download(item) {
  loading.value = item.key
  try {
    const blob = await exportCsv(item.key)
    const url = window.URL.createObjectURL(new Blob([blob], { type: 'text/csv;charset=utf-8' }))
    const a = document.createElement('a')
    a.href = url
    a.download = `${item.key}.csv`
    a.click()
    window.URL.revokeObjectURL(url)
    ElMessage.success('已下载')
  } finally {
    loading.value = ''
  }
}
</script>

<style scoped>
.export-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  margin-bottom: 12px;
  border: 1px solid #ebeef5;
  border-radius: 6px;
}
.export-title {
  font-weight: 600;
  margin-bottom: 2px;
}
.export-desc {
  font-size: 12px;
  color: #909399;
}
</style>
