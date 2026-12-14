<template>
  <div>
    <PageHeader
      title="会籍冻结"
      description="冻结的是会员会籍，不是某一张卡。冻结期间本人全部卡不能核销、充值、退款、挂失补卡，也不能预约课时；解除后按实际冻结天数顺延全部有效卡的到期日。"
    />

    <el-alert
      class="tip"
      type="warning"
      :closable="false"
      show-icon
      title="会籍级冻结"
      description="批准后本人所有有效会员卡都会显示“已冻结”，并全部顺延到期日；提前解冻只保留实际冻结天数。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="9">
        <el-card shadow="never">
          <template #header><b>申请会籍冻结</b></template>

          <el-form label-position="top">
            <el-form-item label="当前有效会员卡">
              <el-tag v-if="activeCardCount" type="success">{{ activeCardCount }} 张，将全部冻结并顺延</el-tag>
              <el-tag v-else type="danger">没有有效会员卡</el-tag>
            </el-form-item>

            <el-form-item label="开始日期">
              <el-date-picker
                v-model="form.startDate"
                type="date"
                placeholder="选择开始日期"
                format="YYYY-MM-DD"
                value-format="YYYY-MM-DD"
                :disabled-date="disabledStartDate"
                class="full-width"
              />
            </el-form-item>

            <el-form-item label="结束日期">
              <el-date-picker
                v-model="form.endDate"
                type="date"
                placeholder="选择结束日期"
                format="YYYY-MM-DD"
                value-format="YYYY-MM-DD"
                :disabled-date="disabledEndDate"
                class="full-width"
              />
            </el-form-item>

            <el-form-item label="申请原因">
              <el-input
                v-model="form.reason"
                type="textarea"
                :rows="2"
                maxlength="200"
                show-word-limit
                placeholder="如：出差、伤病等，店长审批时可见"
              />
            </el-form-item>

            <el-button
              type="primary"
              class="full-width"
              :loading="submitting"
              :disabled="!activeCardCount"
              @click="submit"
            >
              提交冻结申请
            </el-button>
          </el-form>

          <el-alert
            v-if="lastResult"
            class="result-tip"
            type="success"
            :closable="false"
            show-icon
            :title="`申请已提交，等待店长审批（预计影响 ${lastResult.affectedCards || 0} 张卡）`"
          >
            <template #default>
              <div>冻结天数：{{ lastResult.days }} 天</div>
              <div>主卡原到期日：{{ lastResult.oldExpireDate }}</div>
              <div>主卡预计新到期日（审批后生效）：{{ lastResult.newExpireDate }}</div>
              <div>本年度已用：{{ lastResult.usedThisYear }} / {{ lastResult.maxTimesPerYear }} 次</div>
            </template>
          </el-alert>

          <el-alert
            class="assumption-tip"
            type="info"
            :closable="false"
            show-icon
            title="审批流程"
            description="提交后为「待审批」，到期日不变；店长批准后所有有效卡到期日顺延。被拒会记为「已拒绝」。"
          />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="15">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>我的会籍冻结记录</b>
              <el-button link type="primary" @click="loadAll">刷新</el-button>
            </div>
          </template>

          <el-table :data="freezes" size="small" stripe empty-text="暂无冻结记录">
            <el-table-column prop="startDate" label="开始" width="110" />
            <el-table-column prop="endDate" label="结束" width="110" />
            <el-table-column prop="days" label="天数" width="70" align="center" />
            <el-table-column prop="reason" label="申请原因" min-width="130" show-overflow-tooltip />
            <el-table-column prop="rejectReason" label="审批意见" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.rejectReason || '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="statusTagType(row.status)" size="small">
                  {{ freezeStatusLabel(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="申请时间" width="165">
              <template #default="{ row }">{{ formatDateTime(row.appliedAt) }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { listCards } from '../../api/card'
import { createFreeze, listMyFreezes } from '../../api/freeze'
import { getHealth } from '../../api/system'
import { onCardChanged, onClockChanged } from '../../utils/events'
import { formatDateTime } from '../../utils/format'

const cards = ref([])
const freezes = ref([])
const submitting = ref(false)
const lastResult = ref(null)
const today = ref('')

const form = reactive({
  startDate: '',
  endDate: '',
  reason: ''
})

const activeCardCount = computed(() => cards.value.filter((c) => c.status === 'ACTIVE').length)

function freezeStatusLabel(status) {
  return {
    PENDING: '待审批',
    APPROVED: '已生效',
    REJECTED: '已拒绝',
    UNFROZEN: '已解冻'
  }[status] || status
}

function statusTagType(status) {
  return {
    PENDING: 'warning',
    APPROVED: 'success',
    REJECTED: 'danger',
    UNFROZEN: 'info'
  }[status] || 'info'
}

function toDateStr(date) {
  const d = date instanceof Date ? date : new Date(date)
  if (Number.isNaN(d.getTime())) return ''
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

function addDaysStr(text, days) {
  const [y, m, d] = String(text).split('-').map(Number)
  const date = new Date(y, m - 1, d, 12, 0, 0)
  date.setDate(date.getDate() + days)
  return toDateStr(date)
}

/** 开始日期不能早于今天；结束日期不能早于开始，且最多 30 天 */
function disabledStartDate(date) {
  const s = toDateStr(date)
  return Boolean(today.value && s < today.value)
}

function disabledEndDate(date) {
  const s = toDateStr(date)
  if (!s) return false
  if (form.startDate && s < form.startDate) return true
  if (form.startDate && s > addDaysStr(form.startDate, 29)) return true
  return false
}

async function loadToday() {
  try {
    const health = await getHealth()
    today.value = String(health.serverTime || '').slice(0, 10)
  } catch (e) {
    today.value = toDateStr(new Date())
  }
}

async function loadAll() {
  await loadToday()
  try {
    const [cardPage, history] = await Promise.all([
      listCards({}),
      listMyFreezes()
    ])
    cards.value = cardPage.items || []
    freezes.value = history || []
  } catch (e) {
    cards.value = []
    freezes.value = []
  }
}

async function submit() {
  if (!form.startDate || !form.endDate) {
    ElMessage.warning('请选择冻结起止日期')
    return
  }
  if (activeCardCount.value === 0) {
    ElMessage.warning('当前没有有效会员卡，不能申请冻结')
    return
  }

  submitting.value = true
  lastResult.value = null
  try {
    const data = await createFreeze({
      startDate: form.startDate,
      endDate: form.endDate,
      reason: form.reason
    })
    lastResult.value = data
    ElMessage.success('会籍冻结申请已提交，等待店长审批')
    form.startDate = ''
    form.endDate = ''
    form.reason = ''
    await loadAll()
  } finally {
    submitting.value = false
  }
}

let offCard = null
let offClock = null
onMounted(() => {
  loadAll()
  offCard = onCardChanged(loadAll)
  offClock = onClockChanged(loadToday)
})
onBeforeUnmount(() => {
  if (offCard) offCard()
  if (offClock) offClock()
})
</script>

<style scoped>
.full-width {
  width: 100%;
}
.tip {
  margin-bottom: 16px;
}
.result-tip,
.assumption-tip {
  margin-top: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
