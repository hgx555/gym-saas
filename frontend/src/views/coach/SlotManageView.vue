<template>
  <div>
    <PageHeader
      title="我的时段"
      description="教练发布未来可约时段；时长 30~180 分钟，同一教练的时段不能重叠，已有预约的时段不能撤销。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="9">
        <el-card shadow="never">
          <template #header><b>发布新时段</b></template>

          <el-form label-position="top">
            <el-form-item label="开始时间">
              <el-date-picker
                v-model="form.startAt"
                type="datetime"
                placeholder="选择开始时间"
                format="YYYY-MM-DD HH:mm"
                value-format="YYYY-MM-DD HH:mm:ss"
                :disabled-date="disabledDate"
                class="full-width"
              />
            </el-form-item>
            <el-form-item label="结束时间">
              <el-date-picker
                v-model="form.endAt"
                type="datetime"
                placeholder="选择结束时间"
                format="YYYY-MM-DD HH:mm"
                value-format="YYYY-MM-DD HH:mm:ss"
                :disabled-date="disabledDate"
                class="full-width"
              />
            </el-form-item>
            <el-form-item label="预约人数上限">
              <el-input-number v-model="form.capacity" :min="1" :max="20" :step="1" class="full-width" />
            </el-form-item>
            <el-button
              type="primary"
              class="full-width"
              :loading="creating"
              @click="create"
            >
              发布时段
            </el-button>
          </el-form>

          <el-alert
            class="tip"
            type="info"
            :closable="false"
            show-icon
            title="演示提示"
            description="Mock/演示时间固定在 2026-12-01 09:00，建议发布 2026-12-01 12:00 之后的时段。"
          />
          <el-alert
            v-if="!coachId"
            class="tip"
            type="warning"
            :closable="false"
            show-icon
            title="当前账号未绑定教练档案"
            description="后端 /auth/me 已返回 coachId；如果为空，请让店长在 coach.user_id 中绑定后再试。"
          />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="15">
        <el-card shadow="never" class="block">
          <template #header>
            <div class="card-header">
              <b>我的可约时段</b>
              <el-button link type="primary" @click="loadSlots">刷新</el-button>
            </div>
          </template>

          <el-table :data="slots" size="small" stripe empty-text="还没有发布时段">
            <el-table-column label="开始" width="165">
              <template #default="{ row }">{{ formatDateTime(row.startAt) }}</template>
            </el-table-column>
            <el-table-column label="结束" width="165">
              <template #default="{ row }">{{ formatDateTime(row.endAt) }}</template>
            </el-table-column>
            <el-table-column label="容量" width="80" align="center">
              <template #default="{ row }">{{ row.booked }} / {{ row.capacity }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="slotStatusType(row.status)" size="small">
                  {{ slotStatusLabel(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100">
              <template #default="{ row }">
                <el-button
                  link
                  type="danger"
                  :disabled="row.booked > 0 || row.status === 'CLOSED'"
                  @click="remove(row)"
                >
                  撤销
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>

        <el-card shadow="never" class="block">
          <template #header>
            <div class="card-header">
              <b>我的预约</b>
              <el-button link type="primary" @click="loadBookings">刷新</el-button>
            </div>
          </template>

          <el-table :data="bookings" size="small" stripe empty-text="还没有会员预约">
            <el-table-column prop="bookingNo" label="预约号" width="95" />
            <el-table-column label="会员" width="110">
              <template #default="{ row }">{{ memberName(row.memberId) }}</template>
            </el-table-column>
            <el-table-column label="开课时间" width="165">
              <template #default="{ row }">{{ formatDateTime(row.classStartAt) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="bookingStatusType(row.status)" size="small">
                  {{ bookingStatusLabel(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100">
              <template #default="{ row }">
                <el-button
                  link
                  type="primary"
                  :disabled="row.status !== 'BOOKED'"
                  @click="complete(row)"
                >
                  确认上课
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import {
  completeBooking,
  createSlot,
  deleteSlot,
  listBookings,
  listSlots
} from '../../api/booking'
import { searchMembers } from '../../api/member'
import { getHealth } from '../../api/system'
import { useUserStore } from '../../stores/user'
import {
  bookingStatusLabel,
  formatDateTime
} from '../../utils/format'

const userStore = useUserStore()
// 后端 v1 已通过 /auth/me 返回 coachId；没有绑定档案时为空
const coachId = computed(() => userStore.user?.coachId || null)

const slots = ref([])
const bookings = ref([])
const memberMap = ref({})
const creating = ref(false)
const today = ref('')
const nowText = ref('')
const form = reactive({
  startAt: '',
  endAt: '',
  capacity: 1
})

function slotStatusLabel(status) {
  return {
    OPEN: '可预约',
    CLOSED: '已关闭',
    FULL: '已约满',
    EXPIRED: '已过期'
  }[status] || status
}

function slotStatusType(status) {
  return {
    OPEN: 'success',
    CLOSED: 'info',
    FULL: 'warning',
    EXPIRED: 'danger'
  }[status] || 'info'
}

function memberName(id) {
  return memberMap.value[id] || `#${id}`
}

function toDateStr(date) {
  const d = date instanceof Date ? date : new Date(date)
  if (Number.isNaN(d.getTime())) return ''
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

function disabledDate(date) {
  return Boolean(today.value && toDateStr(date) < today.value)
}

async function loadClock() {
  try {
    const health = await getHealth()
    today.value = String(health.serverTime || '').slice(0, 10)
    nowText.value = String(health.serverTime || '').replace('T', ' ').slice(0, 19)
  } catch (e) {
    today.value = toDateStr(new Date())
    nowText.value = ''
  }
}

async function loadMembers() {
  try {
    const page = await searchMembers('')
    const map = {}
    for (const member of page.items || []) map[member.id] = member.name
    memberMap.value = map
  } catch (e) {
    memberMap.value = {}
  }
}

function bookingStatusType(status) {
  return {
    BOOKED: 'success',
    CANCELLED: 'info',
    COMPLETED: 'primary',
    NO_SHOW: 'warning'
  }[status] || 'info'
}

async function loadSlots() {
  if (!coachId.value) {
    slots.value = []
    return
  }
  try {
    const page = await listSlots({ coachId: coachId.value })
    slots.value = page.items || []
  } catch (e) {
    slots.value = []
  }
}

async function loadBookings() {
  try {
    // 教练角色后端会按 token 解析本人，不需要显式传 coachId
    const page = await listBookings({})
    bookings.value = page.items || []
  } catch (e) {
    bookings.value = []
  }
}

async function create() {
  if (!coachId.value) {
    ElMessage.warning('当前账号未绑定教练档案，不能发布时段')
    return
  }
  if (!form.startAt || !form.endAt) {
    ElMessage.warning('请选择开始与结束时间')
    return
  }
  if (nowText.value && form.startAt <= nowText.value) {
    ElMessage.warning('开始时间必须晚于当前时间')
    return
  }

  creating.value = true
  try {
    await createSlot({
      coachId: coachId.value,
      startAt: form.startAt,
      endAt: form.endAt,
      capacity: form.capacity || 1
    })
    ElMessage.success('时段发布成功')
    form.startAt = ''
    form.endAt = ''
    await loadSlots()
  } finally {
    creating.value = false
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(
      `确定撤销 ${formatDateTime(row.startAt)} 的时段吗？`,
      '撤销时段',
      { type: 'warning', confirmButtonText: '撤销', cancelButtonText: '取消' }
    )
    await deleteSlot(row.id)
    ElMessage.success('时段已撤销')
    await loadSlots()
  } catch (e) {
    // 用户取消或接口失败
  }
}

async function complete(row) {
  try {
    await ElMessageBox.confirm(
      `确认 ${formatDateTime(row.classStartAt)} 的课程已完成？确认后将触发上课提成云端计算。`,
      '确认上课',
      { type: 'info', confirmButtonText: '确认', cancelButtonText: '取消' }
    )
    await completeBooking(row.id)
    ElMessage.success('已确认上课，上课提成已触发')
    await loadBookings()
  } catch (e) {
    // 用户取消或接口失败
  }
}

onMounted(() => {
  loadClock()
  loadMembers()
  loadSlots()
  loadBookings()
})
</script>

<style scoped>
.full-width {
  width: 100%;
}
.tip {
  margin-top: 12px;
}
.block {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
