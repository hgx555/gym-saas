<template>
  <div>
    <PageHeader
      title="审计日志"
      description="关键写操作留痕：操作人、对象、前后值、traceId；只追加，不提供修改与删除入口。"
    >
      <template #actions>
        <el-tag type="info">店长只读</el-tag>
      </template>
    </PageHeader>

    <el-card shadow="never" class="filter-card">
      <el-form inline>
        <el-form-item label="动作">
          <el-input
            v-model="filters.action"
            placeholder="如 CHECKIN / CONFIG_UPDATE"
            clearable
            style="width: 220px"
            @keyup.enter="load"
          />
        </el-form-item>
        <el-form-item label="对象类型">
          <el-input
            v-model="filters.objectType"
            placeholder="如 member_card / sys_config"
            clearable
            style="width: 220px"
            @keyup.enter="load"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="load">查询</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <b>日志列表</b>
          <el-button link type="primary" @click="load">刷新</el-button>
        </div>
      </template>

      <el-table :data="logs" size="small" stripe empty-text="暂无审计日志">
        <el-table-column label="时间" width="165">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作人" width="130">
          <template #default="{ row }">
            #{{ row.actorId ?? '—' }}（{{ row.actorRole || '—' }}）
          </template>
        </el-table-column>
        <el-table-column prop="action" label="动作" width="150" />
        <el-table-column prop="objectType" label="对象类型" width="140" />
        <el-table-column prop="objectId" label="对象 ID" width="100" />
        <el-table-column prop="beforeJson" label="变更前" min-width="180" show-overflow-tooltip />
        <el-table-column prop="afterJson" label="变更后" min-width="180" show-overflow-tooltip />
        <el-table-column prop="traceId" label="traceId" min-width="160" show-overflow-tooltip />
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import PageHeader from '../../components/PageHeader.vue'
import { listAuditLogs } from '../../api/audit'
import { formatDateTime } from '../../utils/format'

const logs = ref([])
const filters = reactive({
  action: '',
  objectType: ''
})

async function load() {
  const params = {}
  if (filters.action.trim()) params.action = filters.action.trim()
  if (filters.objectType.trim()) params.objectType = filters.objectType.trim()

  try {
    const page = await listAuditLogs(params)
    logs.value = page.items || []
  } catch (e) {
    logs.value = []
  }
}

onMounted(load)
</script>

<style scoped>
.filter-card {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
