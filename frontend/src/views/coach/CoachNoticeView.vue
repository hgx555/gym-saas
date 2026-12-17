<template>
  <div>
    <PageHeader title="我的通知" description="门店停业、工资扣款等消息会在这里出现；点击“标记已读”清理未读。">
      <template #actions>
        <el-tag type="warning" v-if="unread > 0">未读 {{ unread }}</el-tag>
        <el-button link type="primary" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-card shadow="never">
      <el-table :data="rows" size="small" stripe empty-text="暂无通知">
        <el-table-column label="时间" width="165">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="title" label="标题" min-width="180" />
        <el-table-column prop="content" label="内容" min-width="320" show-overflow-tooltip />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.isRead ? 'info' : 'warning'" size="small">
              {{ row.isRead ? '已读' : '未读' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button v-if="!row.isRead" size="small" @click="read(row)">标记已读</el-button>
            <span v-else class="hint">—</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { coachUnreadCount, listCoachNotices, markCoachNoticeRead } from '../../api/notice'
import { formatDateTime } from '../../utils/format'

const rows = ref([])
const unread = ref(0)

async function load() {
  try {
    rows.value = (await listCoachNotices()) || []
    unread.value = (await coachUnreadCount()).unread || 0
  } catch (e) {
    rows.value = []
  }
}

async function read(row) {
  await markCoachNoticeRead(row.id)
  ElMessage.success('已标记为已读')
  await load()
}

onMounted(load)
</script>

<style scoped>
.hint {
  color: #c0c4cc;
}
</style>
