<template>
  <div>
    <PageHeader
      :title="pageTitle"
      :description="pageDescription"
    >
      <template #actions>
        <el-date-picker
          v-model="range"
          type="daterange"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          :clearable="true"
          style="width: 260px"
          @change="load"
        />
        <el-button link type="primary" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-card v-if="isStaff" shadow="never" class="filter-card">
      <el-form inline>
        <el-form-item label="会员">
          <el-select
            v-model="filters.memberId"
            filterable
            clearable
            placeholder="全部会员"
            style="width: 220px"
          >
            <el-option
              v-for="member in memberOptions"
              :key="member.id"
              :label="`${member.name}（${member.memberNo}）`"
              :value="member.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="教练">
          <el-select
            v-model="filters.coachId"
            filterable
            clearable
            placeholder="全部教练"
            style="width: 180px"
          >
            <el-option
              v-for="coach in coachOptions"
              :key="coach.id"
              :label="coach.name"
              :value="coach.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="学员状态">
          <el-select v-model="filters.status" clearable placeholder="全部状态" style="width: 160px">
            <el-option
              v-for="item in statusOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="load">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card v-if="isStaff" shadow="never" class="pending-card">
      <template #header>
        <div class="card-header">
          <b>待处理课程</b>
          <span class="muted">已开始但未确认的班次；不能代替教练点学员到课</span>
        </div>
      </template>
      <el-table :data="pendingSessions" size="small" stripe empty-text="没有待处理课程">
        <el-table-column label="开课时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.startAt) }}</template>
        </el-table-column>
        <el-table-column label="下课时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.endAt) }}</template>
        </el-table-column>
        <el-table-column prop="coachName" label="教练" width="110" />
        <el-table-column prop="bookedCount" label="待上课人数" width="110" align="center" />
        <el-table-column label="班次状态" width="130">
          <template #default="{ row }">
            <el-tag :type="attendanceStatusTagType(row.attendanceStatus)" size="small">
              {{ attendanceStatusLabel(row.attendanceStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150">
          <template #default="{ row }">
            <el-button link type="danger" @click="openException(row)">登记异常取消</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-row :gutter="16" v-loading="loading">
      <el-col v-for="card in summaryCards" :key="card.label" :xs="12" :md="6">
        <el-card shadow="never" class="kpi">
          <div class="kpi__label">{{ card.label }}</div>
          <div class="kpi__value" :class="card.cls">{{ card.value }}</div>
          <div class="kpi__hint">{{ card.hint }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" v-loading="loading">
      <template #header>
        <div class="card-header">
          <b>{{ rangeText || '今日' }} 到课记录</b>
          <span class="muted">已到课 / 学员未到 / 异常取消都会留记录</span>
        </div>
      </template>

      <el-table :data="records" size="small" stripe empty-text="该时间段没有到课记录">
        <el-table-column label="上课时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.classStartAt) }}</template>
        </el-table-column>
        <el-table-column prop="coachName" label="教练" width="100" />
        <el-table-column prop="memberName" label="学员" width="100" />
        <el-table-column prop="memberNo" label="会员号" width="90" />
        <el-table-column prop="bookingNo" label="预约号" width="95" />
        <el-table-column label="学员状态" width="130">
          <template #default="{ row }">
            <el-tag :type="bookingStatusTagType(row.status)" size="small">
              {{ bookingStatusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="班次状态" width="130">
          <template #default="{ row }">
            <el-tag :type="attendanceStatusTagType(row.sessionStatus)" size="small">
              {{ attendanceStatusLabel(row.sessionStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="课时处理" width="110">
          <template #default="{ row }">
            <span v-if="row.refunded > 0" class="refunded">已退课时</span>
            <span v-else-if="row.status === 'NO_SHOW'" class="not-refunded">不退回</span>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="备注 / 原因" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.settleNote || row.sessionNote || row.cancelNote || '—' }}
          </template>
        </el-table-column>
        <el-table-column label="确认时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.settledAt) }}</template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog
      v-model="exceptionDialog.visible"
      title="登记异常取消"
      width="480px"
      :close-on-click-modal="false"
    >
      <el-alert
        v-if="exceptionDialog.item"
        type="warning"
        :closable="false"
        show-icon
        :title="`${formatDateTime(exceptionDialog.item.startAt)} · ${exceptionDialog.item.coachName} · ${exceptionDialog.item.bookedCount} 名学员`"
      />
      <el-form label-position="top" class="exception-form">
        <el-form-item label="取消原因">
          <el-radio-group v-model="exceptionDialog.reason">
            <el-radio label="COACH_ABSENT">教练原因</el-radio>
            <el-radio label="FORCE_MAJEURE">不可抗力</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input
            v-model="exceptionDialog.note"
            type="textarea"
            :rows="2"
            maxlength="200"
            show-word-limit
            placeholder="例如：教练临时身体不适 / 场馆停电"
          />
        </el-form-item>
        <el-alert
          type="info"
          :closable="false"
          show-icon
          :title="`提交后将整班取消，并为 ${exceptionDialog.item?.bookedCount ?? 0} 名待上课学员各退回 1 课时`"
        />
      </el-form>
      <template #footer>
        <el-button @click="exceptionDialog.visible = false">取消</el-button>
        <el-button type="danger" :loading="exceptionDialog.submitting" @click="submitException">
          确认取消并退课时
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../components/PageHeader.vue'
import {
  listAttendanceRecords,
  listPendingAttendance,
  settleSlotAttendance
} from '../api/attendance'
import { listCoachOptions } from '../api/coach'
import { searchMembers } from '../api/member'
import { useUserStore } from '../stores/user'
import {
  attendanceStatusLabel,
  attendanceStatusTagType,
  bookingStatusLabel,
  bookingStatusTagType,
  formatDateTime
} from '../utils/format'

const userStore = useUserStore()
const role = computed(() => userStore.role)
const isStaff = computed(() => ['RECEPTION', 'MANAGER'].includes(role.value))
const pageTitle = computed(() =>
  role.value === 'MEMBER' || role.value === 'COACH' ? '我的上课记录' : '上课记录'
)
const pageDescription = computed(() => {
  if (role.value === 'MEMBER') return '只能查看本人的到课、未到与取消记录。'
  if (role.value === 'COACH') return '查看本人班次的学员到课情况。'
  return '可按会员、教练、时间筛选，也可直接查看全部；售课与签到等记录不在此页。'
})

const loading = ref(false)
const range = ref([])
const summary = ref({})
const records = ref([])
const memberOptions = ref([])
const coachOptions = ref([])
const filters = reactive({ memberId: null, coachId: null, status: '' })
const pendingSessions = ref([])

const statusOptions = [
  { value: 'COMPLETED', label: '已到课' },
  { value: 'NO_SHOW', label: '学员未到' },
  { value: 'COACH_CANCELLED', label: '教练原因取消' },
  { value: 'FORCE_CANCELLED', label: '不可抗力取消' },
  { value: 'CANCELLED', label: '已取消' },
  { value: 'BOOKED', label: '待上课' }
]

const rangeText = computed(() =>
  range.value && range.value.length === 2 ? `${range.value[0]} 至 ${range.value[1]}` : ''
)

const summaryCards = computed(() => [
  {
    label: '记录总数',
    value: summary.value.total ?? 0,
    hint: '当前筛选范围',
    cls: ''
  },
  {
    label: '已到课',
    value: summary.value.completed ?? 0,
    hint: '正常消耗课时',
    cls: 'kpi__value--good'
  },
  {
    label: '学员未到',
    value: summary.value.noShow ?? 0,
    hint: '不退课时',
    cls: 'kpi__value--warn'
  },
  {
    label: '异常取消',
    value: summary.value.cancelled ?? 0,
    hint: `${summary.value.refunded ?? 0} 条已退课时`,
    cls: 'kpi__value--danger'
  }
])

async function loadMembers() {
  if (!isStaff.value) return
  try {
    const page = await searchMembers('')
    memberOptions.value = page.items || []
  } catch (e) {
    memberOptions.value = []
  }
}

async function loadCoaches() {
  if (!isStaff.value) return
  try {
    coachOptions.value = (await listCoachOptions()) || []
  } catch (e) {
    coachOptions.value = []
  }
}

async function loadPending() {
  if (!isStaff.value) return
  try {
    pendingSessions.value = (await listPendingAttendance()) || []
  } catch (e) {
    pendingSessions.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const params = {}
    if (range.value && range.value.length === 2) {
      params.from = range.value[0]
      params.to = range.value[1]
    }
    if (isStaff.value) {
      if (filters.memberId) params.memberId = filters.memberId
      if (filters.coachId) params.coachId = filters.coachId
    }
    if (filters.status) params.status = filters.status

    const data = await listAttendanceRecords(params)
    summary.value = data.summary || {}
    records.value = data.records || []
    if (!range.value || range.value.length !== 2) {
      range.value = [data.from, data.to]
    }
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.memberId = null
  filters.coachId = null
  filters.status = ''
  load()
}

const exceptionDialog = reactive({
  visible: false,
  submitting: false,
  item: null,
  reason: 'COACH_ABSENT',
  note: ''
})

function openException(item) {
  exceptionDialog.item = item
  exceptionDialog.reason = 'COACH_ABSENT'
  exceptionDialog.note = ''
  exceptionDialog.visible = true
}

async function submitException() {
  if (!exceptionDialog.item) return
  exceptionDialog.submitting = true
  try {
    const result = await settleSlotAttendance(exceptionDialog.item.slotId, {
      coachPresent: false,
      cancelReason: exceptionDialog.reason,
      note: exceptionDialog.note || null,
      students: []
    })
    ElMessage.success(`已取消课程，退回 ${result.refundedCount ?? 0} 名学员的课时`)
    exceptionDialog.visible = false
    await Promise.all([load(), loadPending()])
  } finally {
    exceptionDialog.submitting = false
  }
}

onMounted(async () => {
  await Promise.all([loadMembers(), loadCoaches(), load()])
  await loadPending()
})
</script>

<style scoped>
.filter-card {
  margin-bottom: 16px;
}
.pending-card {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.muted {
  color: #909399;
  font-size: 12px;
}
.kpi {
  margin-bottom: 16px;
}
.kpi__label {
  color: #909399;
  font-size: 13px;
}
.kpi__value {
  font-size: 26px;
  font-weight: 600;
  margin: 6px 0 2px;
  color: #409eff;
}
.kpi__value--good {
  color: #67c23a;
}
.kpi__value--warn {
  color: #e6a23c;
}
.kpi__value--danger {
  color: #f56c6c;
}
.kpi__hint {
  color: #b1b3b8;
  font-size: 12px;
}
.refunded {
  color: #67c23a;
}
.not-refunded {
  color: #e6a23c;
}
.exception-form {
  margin-top: 16px;
}
</style>
