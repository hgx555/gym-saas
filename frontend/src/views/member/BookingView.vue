<template>
  <div>
    <PageHeader
      title="预约课时"
      description="选择可约时段预约私教；取消时系统按“距开课 2 小时”规则判定是否退回课时，页面只展示判定结果。"
    >
      <template #actions>
        <el-card shadow="never" class="balance-card">
          <span class="balance-label">当前课时</span>
          <span class="balance-value">{{ credits.balance ?? '—' }}</span>
          <span class="balance-unit">节</span>
        </el-card>
      </template>
    </PageHeader>

    <el-row :gutter="16">
      <el-col :xs="24" :md="12">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>可约时段</b>
              <el-button link type="primary" @click="loadAll">刷新</el-button>
            </div>
          </template>

          <el-table :data="openSlots" size="small" stripe empty-text="暂无可约时段" max-height="360">
            <el-table-column label="时间" width="180">
              <template #default="{ row }">
                {{ formatDateTime(row.startAt) }}
              </template>
            </el-table-column>
            <el-table-column label="教练" width="110">
              <template #default="{ row }">{{ row.coachName || coachName(row.coachId) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.status === 'OPEN' ? 'success' : 'info'" size="small">
                  {{ row.status === 'OPEN' ? '可约' : '不可约' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="90">
              <template #default="{ row }">
                <el-button
                  link
                  type="primary"
                  :disabled="row.status !== 'OPEN'"
                  @click="bookSlot(row)"
                >
                  预约
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="12">
        <el-card shadow="never">
          <template #header><b>我的预约</b></template>

          <el-table :data="bookings" size="small" stripe empty-text="暂无预约" max-height="360">
            <el-table-column prop="bookingNo" label="预约号" width="95" />
            <el-table-column label="教练" width="110">
              <template #default="{ row }">{{ row.coachName || coachName(row.coachId) }}</template>
            </el-table-column>
            <el-table-column label="开课时间" width="165">
              <template #default="{ row }">{{ formatDateTime(row.classStartAt) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="bookingStatusType(row.status)" size="small">
                  {{ bookingStatusLabel(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="80">
              <template #default="{ row }">
                <el-button
                  link
                  type="danger"
                  :disabled="row.status !== 'BOOKED'"
                  @click="cancel(row)"
                >
                  取消
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-alert
            class="rule-tip"
            type="info"
            :closable="false"
            show-icon
            title="取消规则"
            description="距开课超过 2 小时：退回 1 课时；2 小时以内：不退回；已开课：会员不能自行取消。"
          />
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
  book,
  cancelBooking,
  listBookings,
  listCredits,
  listSlots
} from '../../api/booking'
import { loadCoachOptions, coachName } from '../../utils/coaches'
import {
  bookingStatusLabel,
  formatDateTime
} from '../../utils/format'

const slots = ref([])
const bookings = ref([])
const credits = reactive({ balance: null })

const openSlots = computed(() => slots.value.filter((s) => s.status === 'OPEN'))

function bookingStatusType(status) {
  return {
    BOOKED: 'success',
    CANCELLED: 'info',
    COMPLETED: 'primary',
    NO_SHOW: 'warning',
    COACH_CANCELLED: 'danger',
    FORCE_CANCELLED: 'danger'
  }[status] || 'info'
}

async function loadAll() {
  try {
    const [slotPage, bookingPage, creditData] = await Promise.all([
      listSlots({}),
      listBookings({}),
      listCredits({})
    ])
    slots.value = slotPage.items || []
    bookings.value = bookingPage.items || []
    credits.balance = creditData.balance
  } catch (e) {
    // 拦截器已提示
  }
}

async function bookSlot(slot) {
  try {
    await ElMessageBox.confirm(
      `确定预约 ${formatDateTime(slot.startAt)} 的 ${slot.coachName || coachName(slot.coachId)} 课程吗？预约成功将扣 1 课时。`,
      '确认预约',
      { type: 'info', confirmButtonText: '预约', cancelButtonText: '取消' }
    )
    await book(slot.id)
    ElMessage.success('预约成功，已扣 1 课时')
    await loadAll()
  } catch (e) {
    // 用户取消或接口失败
  }
}

async function cancel(row) {
  try {
    await ElMessageBox.confirm(
      `确定取消 ${formatDateTime(row.classStartAt)} 的预约吗？\n距开课超过 2 小时退回 1 课时，2 小时以内不退回；最终以系统判定为准。`,
      '取消预约',
      { type: 'warning', confirmButtonText: '取消预约', cancelButtonText: '再想想' }
    )
    const data = await cancelBooking(row.id)
    if (data.refunded) {
      ElMessage.success(
        `已取消，距开课 ${data.hoursBeforeClass} 小时，退回 1 课时；当前 ${data.creditBalance} 课时`
      )
    } else {
      ElMessage.warning(
        `已取消，距开课 ${data.hoursBeforeClass} 小时，本次不退回课时；当前 ${data.creditBalance} 课时`
      )
    }
    await loadAll()
  } catch (e) {
    // 用户取消或接口失败
  }
}

onMounted(() => {
  loadCoachOptions(true)
  loadAll()
})
</script>

<style scoped>
.balance-card {
  display: flex;
  align-items: baseline;
  gap: 6px;
  padding: 8px 14px;
}
.balance-label {
  font-size: 12px;
  color: #909399;
}
.balance-value {
  font-size: 24px;
  font-weight: 700;
  color: #409eff;
}
.balance-unit {
  font-size: 12px;
  color: #909399;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.rule-tip {
  margin-top: 12px;
}
</style>
