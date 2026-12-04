<template>
  <div>
    <PageHeader
      title="提醒中心"
      description="到期前 15/7 天与连续 30 天未入场提醒；定时与手动触发共用同一后端入口，重复触发不新增。"
    >
      <template #actions>
        <el-button
          v-if="isManager"
          type="primary"
          :loading="running"
          @click="runNow"
        >
          立即执行每日任务
        </el-button>
      </template>
    </PageHeader>

    <el-alert
      v-if="memberPermissionGap"
      class="tip"
      type="warning"
      :closable="false"
      show-icon
      title="会员提醒权限待后端补充"
      description="后端 GET /api/reminders 目前只允许前台/店长；允许 MEMBER 并按本人过滤的改动已发给 shxtts。Mock 模式下列表可用。"
    />

    <el-card shadow="never" class="filter-card">
      <el-form inline>
        <el-form-item label="提醒日期">
          <el-date-picker
            v-model="filters.date"
            type="date"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            clearable
            style="width: 150px"
          />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="filters.type" clearable placeholder="全部" style="width: 170px">
            <el-option label="到期前 15 天" value="EXPIRY_15" />
            <el-option label="到期前 7 天" value="EXPIRY_7" />
            <el-option label="连续 30 天未入场" value="INACTIVE_30" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.handled" clearable placeholder="全部" style="width: 120px">
            <el-option label="未处理" :value="false" />
            <el-option label="已处理" :value="true" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="load">查询</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <b>提醒列表</b>
          <el-button link type="primary" @click="load">刷新</el-button>
        </div>
      </template>

      <el-table :data="reminders" size="small" stripe empty-text="暂无提醒">
        <el-table-column prop="remindDate" label="提醒日期" width="110" />
        <el-table-column label="类型" width="150">
          <template #default="{ row }">{{ reminderTypeLabel(row.bizType) }}</template>
        </el-table-column>
        <el-table-column prop="memberNo" label="会员号" width="100" />
        <el-table-column prop="content" label="内容" min-width="280" show-overflow-tooltip />
        <el-table-column label="状态" width="95">
          <template #default="{ row }">
            <el-tag :type="row.handled ? 'success' : 'warning'" size="small">
              {{ row.handled ? '已处理' : '未处理' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="95">
          <template #default="{ row }">
            <el-button
              v-if="canHandle && !row.handled"
              link
              type="primary"
              @click="handle(row)"
            >
              标记处理
            </el-button>
            <span v-else>—</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../components/PageHeader.vue'
import {
  handleReminder,
  listReminders,
  runReminders
} from '../api/reminder'
import { useUserStore } from '../stores/user'
import { reminderTypeLabel } from '../utils/format'

const userStore = useUserStore()
const isManager = userStore.role === 'MANAGER'
const isMember = userStore.role === 'MEMBER'
const canHandle = computed(() => ['RECEPTION', 'MANAGER'].includes(userStore.role))

const reminders = ref([])
const running = ref(false)
const memberPermissionGap = ref(false)
const filters = reactive({
  date: '',
  type: '',
  handled: ''
})

async function load() {
  memberPermissionGap.value = false
  const params = {}
  if (filters.date) params.date = filters.date
  if (filters.handled !== '') params.handled = filters.handled

  try {
    const page = await listReminders(params)
    let items = page.items || []
    // 后端 list 暂不支持 type 过滤，这里前端过滤
    if (filters.type) items = items.filter((r) => r.bizType === filters.type)
    reminders.value = items
  } catch (e) {
    reminders.value = []
    if (isMember && e?.code === 40300) {
      memberPermissionGap.value = true
    }
  }
}

async function runNow() {
  try {
    await ElMessageBox.confirm(
      '手动触发与定时任务共用同一入口；同一天重复触发不会新增提醒。确定执行吗？',
      '立即执行每日任务',
      { type: 'warning', confirmButtonText: '执行', cancelButtonText: '取消' }
    )
    running.value = true
    const data = await runReminders()
    ElMessage.success(`执行完成：新增 ${data.created} 条，跳过 ${data.skipped} 条`)
    await load()
  } catch (e) {
    // 用户取消或接口失败
  } finally {
    running.value = false
  }
}

async function handle(row) {
  try {
    await handleReminder(row.id)
    ElMessage.success('已标记为处理')
    await load()
  } catch (e) {
    // 拦截器已提示
  }
}

onMounted(load)
</script>

<style scoped>
.filter-card {
  margin-bottom: 16px;
}
.tip {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
