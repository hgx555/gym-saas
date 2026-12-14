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
            description="演示时间固定在 2026-12-01 09:00，建议发布 2026-12-01 12:00 之后的时段。"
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
                <el-tag :type="bookingStatusTagType(row.status)" size="small">
                  {{ bookingStatusLabel(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="110">
              <template #default="{ row }">
                <el-button link type="primary" @click="openAttendance(row.slotId)">
                  {{ row.status === 'BOOKED' ? '整班确认' : '查看' }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog
      v-model="attendanceDialog.visible"
      title="上课确认"
      width="760px"
      :close-on-click-modal="false"
    >
      <div v-loading="attendanceDialog.loading">
        <el-descriptions v-if="attendanceDialog.slot" :column="2" border size="small">
          <el-descriptions-item label="课程时间">
            {{ formatDateTime(attendanceDialog.slot.startAt) }} ~
            {{ formatDateTime(attendanceDialog.slot.endAt) }}
          </el-descriptions-item>
          <el-descriptions-item label="教练">
            {{ attendanceDialog.coachName || '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="班次状态">
            <el-tag :type="attendanceStatusTagType(attendanceDialog.slot.attendanceStatus)" size="small">
              {{ attendanceStatusLabel(attendanceDialog.slot.attendanceStatus) }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="预约人数">
            {{ attendanceDialog.bookings.length }} 人
          </el-descriptions-item>
        </el-descriptions>

        <el-alert
          v-if="attendanceDialog.slot && !attendanceDialog.canSettle"
          class="tip"
          type="info"
          :closable="false"
          show-icon
          :title="`该课程已结算：${attendanceStatusLabel(attendanceDialog.slot.attendanceStatus)}，不能再修改`"
        />

        <el-form v-if="attendanceDialog.canSettle" label-position="top" class="attendance-form">
          <el-form-item label="教练是否到课">
            <el-radio-group v-model="attendanceDialog.coachPresent">
              <el-radio :label="true">教练已到课</el-radio>
              <el-radio :label="false">教练未到 / 课程取消</el-radio>
            </el-radio-group>
          </el-form-item>

          <el-alert
            v-if="!attendanceDialog.coachPresent"
            class="tip"
            type="warning"
            :closable="false"
            show-icon
            :title="`将取消整班课程，并为 ${bookedStudents.length} 名待上课学员各退回 1 课时`"
          />

          <el-form-item v-else label="学员到课情况">
            <div class="roster-toolbar">
              <el-button size="small" @click="setAllAttended(true)">全部到课</el-button>
              <el-button size="small" @click="setAllAttended(false)">全部未到</el-button>
              <span class="muted">未到学员不退回课时</span>
            </div>
          </el-form-item>

          <el-table
            v-if="attendanceDialog.bookings.length"
            :data="attendanceDialog.bookings"
            size="small"
            stripe
            class="roster-table"
          >
            <el-table-column prop="bookingNo" label="预约号" width="100" />
            <el-table-column prop="memberName" label="学员" width="120" />
            <el-table-column prop="memberNo" label="会员号" width="100" />
            <el-table-column label="预约状态" width="120">
              <template #default="{ row }">
                <el-tag :type="bookingStatusTagType(row.status)" size="small">
                  {{ bookingStatusLabel(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="到课情况" min-width="180">
              <template #default="{ row }">
                <el-radio-group
                  v-if="attendanceDialog.canSettle && row.status === 'BOOKED' && attendanceDialog.coachPresent"
                  v-model="attendanceDialog.attended[row.bookingId]"
                >
                  <el-radio :label="true">到课</el-radio>
                  <el-radio :label="false">未到</el-radio>
                </el-radio-group>
                <span v-else class="muted">
                  {{ row.status === 'BOOKED' ? '按整班规则处理' : bookingStatusLabel(row.status) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <el-alert
            v-else
            class="tip"
            type="info"
            :closable="false"
            show-icon
            title="该班次没有待上课学员"
          />

          <el-form-item v-if="!attendanceDialog.coachPresent" label="取消原因" class="tip">
            <el-radio-group v-model="attendanceDialog.cancelReason">
              <el-radio label="COACH_ABSENT">教练原因</el-radio>
              <el-radio label="FORCE_MAJEURE">不可抗力</el-radio>
            </el-radio-group>
          </el-form-item>

          <el-form-item label="备注（选填）">
            <el-input
              v-model="attendanceDialog.note"
              type="textarea"
              :rows="2"
              maxlength="200"
              show-word-limit
              placeholder="例如：教练临时身体不适 / 场馆停电"
            />
          </el-form-item>
        </el-form>

        <el-alert
          v-if="attendanceDialog.slot && !attendanceDialog.canSettle && attendanceDialog.slot.attendanceNote"
          class="tip"
          type="info"
          :closable="false"
          show-icon
          :title="`结算备注：${attendanceDialog.slot.attendanceNote}`"
        />
      </div>

      <template #footer>
        <el-button @click="attendanceDialog.visible = false">关闭</el-button>
        <el-button
          v-if="attendanceDialog.canSettle"
          type="primary"
          :loading="attendanceDialog.submitting"
          @click="submitAttendance"
        >
          提交结算
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import {
  createSlot,
  deleteSlot,
  listBookings,
  listSlots
} from '../../api/booking'
import { getSlotAttendance, settleSlotAttendance } from '../../api/attendance'
import { searchMembers } from '../../api/member'
import { getHealth } from '../../api/system'
import { useUserStore } from '../../stores/user'
import {
  attendanceStatusLabel,
  attendanceStatusTagType,
  bookingStatusLabel,
  bookingStatusTagType,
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

const attendanceDialog = reactive({
  visible: false,
  loading: false,
  submitting: false,
  slot: null,
  coachName: '',
  bookings: [],
  canSettle: false,
  coachPresent: true,
  cancelReason: 'COACH_ABSENT',
  note: '',
  attended: {}
})

const bookedStudents = computed(() =>
  attendanceDialog.bookings.filter((booking) => booking.status === 'BOOKED')
)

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

async function openAttendance(slotId) {
  attendanceDialog.visible = true
  attendanceDialog.loading = true
  attendanceDialog.slot = null
  attendanceDialog.coachName = ''
  attendanceDialog.bookings = []
  attendanceDialog.canSettle = false
  attendanceDialog.coachPresent = true
  attendanceDialog.cancelReason = 'COACH_ABSENT'
  attendanceDialog.note = ''
  attendanceDialog.attended = {}

  try {
    const data = await getSlotAttendance(slotId)
    attendanceDialog.slot = data.slot
    attendanceDialog.coachName = data.coachName
    attendanceDialog.bookings = data.bookings || []
    attendanceDialog.canSettle = Boolean(data.canSettle)
    attendanceDialog.note = data.slot?.attendanceNote || ''
    const choices = {}
    for (const booking of attendanceDialog.bookings) {
      if (booking.status === 'BOOKED') choices[booking.bookingId] = true
    }
    attendanceDialog.attended = choices
  } catch (e) {
    attendanceDialog.visible = false
  } finally {
    attendanceDialog.loading = false
  }
}

function setAllAttended(value) {
  for (const booking of bookedStudents.value) {
    attendanceDialog.attended[booking.bookingId] = value
  }
}

async function submitAttendance() {
  if (!attendanceDialog.slot || !attendanceDialog.canSettle) return
  if (!attendanceDialog.coachPresent) {
    if (!attendanceDialog.cancelReason) {
      ElMessage.warning('请选择取消原因')
      return
    }
    try {
      await ElMessageBox.confirm(
        `确定取消 ${formatDateTime(attendanceDialog.slot.startAt)} 的整班课程吗？\n` +
          `将为 ${bookedStudents.value.length} 名待上课学员各退回 1 课时。`,
        '确认取消课程',
        { type: 'warning', confirmButtonText: '确认取消', cancelButtonText: '返回' }
      )
    } catch (e) {
      return
    }
  }

  const students = bookedStudents.value.map((booking) => ({
    bookingId: booking.bookingId,
    attended: Boolean(attendanceDialog.attended[booking.bookingId])
  }))
  attendanceDialog.submitting = true
  try {
    const result = await settleSlotAttendance(attendanceDialog.slot.id, {
      coachPresent: attendanceDialog.coachPresent,
      cancelReason: attendanceDialog.coachPresent ? null : attendanceDialog.cancelReason,
      note: attendanceDialog.note || null,
      students
    })
    if (attendanceDialog.coachPresent) {
      ElMessage.success(
        `已结算：到课 ${result.attendedCount ?? 0} 人，未到 ${result.noShowCount ?? 0} 人`
      )
    } else {
      ElMessage.success(`已取消课程，退回 ${result.refundedCount ?? 0} 名学员的课时`)
    }
    attendanceDialog.visible = false
    await Promise.all([loadSlots(), loadBookings()])
  } finally {
    attendanceDialog.submitting = false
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
.attendance-form {
  margin-top: 16px;
}
.roster-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.roster-table {
  margin: 8px 0 18px;
}
.muted {
  color: #909399;
  font-size: 12px;
}
</style>
