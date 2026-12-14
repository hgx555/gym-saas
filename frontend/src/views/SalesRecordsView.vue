<template>
  <div>
    <PageHeader
      title="营业记录"
      description="按天查看售卡、课时购买、储值卡充值三类记录；总营业额 = 售卡营业额 + 课时营业额 + 充值营业额。售课由前台办理，店长只读。"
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

    <el-card v-if="isReception" shadow="never" class="sale-card">
      <template #header>
        <div class="card-header">
          <b>前台售课</b>
          <span class="muted">课时单价与节数由前台手动输入；售课不计入教练销售提成</span>
        </div>
      </template>

      <el-form :inline="true" label-width="82px" class="sale-form">
        <el-form-item label="会员">
          <el-select
            v-model="form.memberId"
            filterable
            placeholder="搜索姓名 / 会员号"
            style="width: 230px"
          >
            <el-option
              v-for="member in memberOptions"
              :key="member.id"
              :label="`${member.name}（${member.memberNo}）`"
              :value="member.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="课时单价">
          <el-input-number
            v-model="form.unitPrice"
            :min="0.01"
            :max="100000"
            :precision="2"
            :step="10"
            style="width: 150px"
          />
        </el-form-item>
        <el-form-item label="购买节数">
          <el-input-number
            v-model="form.lessons"
            :min="1"
            :max="200"
            :precision="0"
            :step="1"
            style="width: 130px"
          />
        </el-form-item>
        <el-form-item label="收款方式">
          <el-select v-model="form.paymentMethod" style="width: 120px">
            <el-option label="现金" value="CASH" />
            <el-option label="微信" value="WECHAT" />
            <el-option label="支付宝" value="ALIPAY" />
            <el-option label="银行卡" value="BANK_CARD" />
            <el-option label="其他" value="OTHER" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" maxlength="200" placeholder="可选" style="width: 210px" />
        </el-form-item>
        <el-form-item label="应收金额">
          <span class="amount">¥{{ formatMoney(computedAmount) }}</span>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="submitting" @click="submit">确认售课</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-alert
      v-else
      class="readonly-tip"
      type="info"
      :closable="false"
      show-icon
      title="店长可查看营业记录；售课只允许前台办理。"
    />

    <el-row :gutter="16" v-loading="loading">
      <el-col v-for="card in summaryCards" :key="card.label" :xs="12" :md="6">
        <el-card shadow="never" class="kpi">
          <div class="kpi__label">{{ card.label }}</div>
          <div class="kpi__value" :class="card.cls">¥{{ card.value }}</div>
          <div class="kpi__hint">{{ card.hint }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" v-loading="loading" class="records-card">
      <template #header>
        <div class="card-header">
          <b>{{ rangeText || '今日' }} 营业明细</b>
          <span class="muted">按业务时间统计，精确到天</span>
        </div>
      </template>

      <el-tabs v-model="activeTab">
        <el-tab-pane :label="`售卡记录（${cardSales.length}）`" name="cards">
          <el-table :data="cardSales" size="small" stripe empty-text="该时间段没有售卡记录">
            <el-table-column label="时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column prop="memberName" label="会员" width="110" />
            <el-table-column prop="memberNo" label="会员号" width="100" />
            <el-table-column prop="cardNo" label="卡号" width="110" />
            <el-table-column prop="cardTypeName" label="卡种" min-width="150" />
            <el-table-column label="类型" width="90">
              <template #default="{ row }">{{ cardCategoryLabel(row.category) }}</template>
            </el-table-column>
            <el-table-column label="成交金额" width="120" align="right">
              <template #default="{ row }">¥{{ formatMoney(row.amount) }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="`课时购买（${courseSales.length}）`" name="courses">
          <el-table :data="courseSales" size="small" stripe empty-text="该时间段没有课时购买记录">
            <el-table-column label="时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column prop="memberName" label="会员" width="110" />
            <el-table-column prop="memberNo" label="会员号" width="100" />
            <el-table-column prop="lessons" label="购买节数" width="100" align="center" />
            <el-table-column label="课时单价" width="110" align="right">
              <template #default="{ row }">¥{{ formatMoney(row.unitPrice) }}</template>
            </el-table-column>
            <el-table-column label="成交金额" width="120" align="right">
              <template #default="{ row }">¥{{ formatMoney(row.amount) }}</template>
            </el-table-column>
            <el-table-column label="收款方式" width="100">
              <template #default="{ row }">{{ paymentMethodLabel(row.paymentMethod) }}</template>
            </el-table-column>
            <el-table-column prop="operatorName" label="经办前台" width="110" />
            <el-table-column prop="remark" label="备注" min-width="130" show-overflow-tooltip />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="`充值记录（${recharges.length}）`" name="recharges">
          <el-table :data="recharges" size="small" stripe empty-text="该时间段没有充值记录">
            <el-table-column label="时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column prop="memberName" label="会员" width="110" />
            <el-table-column prop="memberNo" label="会员号" width="100" />
            <el-table-column prop="cardNo" label="卡号" width="110" />
            <el-table-column label="充值金额" width="120" align="right">
              <template #default="{ row }">¥{{ formatMoney(row.amount) }}</template>
            </el-table-column>
            <el-table-column prop="operatorName" label="经办人" width="110" />
            <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../components/PageHeader.vue'
import { getSalesRecords, purchaseCourse } from '../api/sales'
import { searchMembers } from '../api/member'
import { useUserStore } from '../stores/user'
import {
  cardCategoryLabel,
  formatDateTime,
  formatMoney,
  paymentMethodLabel
} from '../utils/format'

const userStore = useUserStore()
const isReception = computed(() => userStore.role === 'RECEPTION')

const loading = ref(false)
const submitting = ref(false)
const range = ref([])
const activeTab = ref('cards')
const summary = ref({})
const cardSales = ref([])
const courseSales = ref([])
const recharges = ref([])
const memberOptions = ref([])

const form = reactive({
  memberId: null,
  lessons: 10,
  unitPrice: 100,
  paymentMethod: 'CASH',
  remark: ''
})

const computedAmount = computed(() => {
  const unit = Number(form.unitPrice) || 0
  const lessons = Number(form.lessons) || 0
  return Math.round(unit * lessons * 100) / 100
})

const rangeText = computed(() =>
  range.value && range.value.length === 2 ? `${range.value[0]} 至 ${range.value[1]}` : ''
)

const summaryCards = computed(() => [
  {
    label: '售卡营业额',
    value: summary.value.cardSalesAmount ?? '0.00',
    hint: `${summary.value.cardSalesCount ?? 0} 笔售卡`,
    cls: 'kpi__value--card'
  },
  {
    label: '课时营业额',
    value: summary.value.courseSalesAmount ?? '0.00',
    hint: `售出 ${summary.value.courseLessonsSold ?? 0} 节课`,
    cls: 'kpi__value--course'
  },
  {
    label: '充值营业额',
    value: summary.value.rechargeAmount ?? '0.00',
    hint: `${summary.value.rechargeCount ?? 0} 笔充值`,
    cls: 'kpi__value--recharge'
  },
  {
    label: '总营业额',
    value: summary.value.totalRevenue ?? '0.00',
    hint: '售卡 + 课时 + 充值',
    cls: 'kpi__value--total'
  }
])

async function loadMembers() {
  try {
    const page = await searchMembers('')
    memberOptions.value = page.items || []
  } catch (e) {
    memberOptions.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const params = range.value && range.value.length === 2
      ? { from: range.value[0], to: range.value[1] }
      : {}
    const data = await getSalesRecords(params)
    summary.value = data.summary || {}
    cardSales.value = data.cardSales || []
    courseSales.value = data.courseSales || []
    recharges.value = data.recharges || []
    if (!range.value || range.value.length !== 2) {
      range.value = [data.from, data.to]
    }
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (!form.memberId) {
    ElMessage.warning('请选择会员')
    return
  }
  if (!form.lessons || form.lessons < 1) {
    ElMessage.warning('购买节数至少为 1')
    return
  }
  if (!form.unitPrice || form.unitPrice <= 0) {
    ElMessage.warning('课时单价必须大于 0')
    return
  }

  submitting.value = true
  try {
    const result = await purchaseCourse({
      memberId: form.memberId,
      lessons: form.lessons,
      unitPrice: form.unitPrice,
      paymentMethod: form.paymentMethod,
      remark: form.remark || null
    })
    ElMessage.success(
      `售课成功：${result.lessons} 节，金额 ¥${formatMoney(result.amount)}`
      + `，会员剩余课时 ${result.creditBalanceAfter ?? '—'}`
    )
    form.remark = ''
    activeTab.value = 'courses'
    await load()
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  if (isReception.value) loadMembers()
  load()
})
</script>

<style scoped>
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
.sale-card {
  margin-bottom: 16px;
}
.sale-form {
  margin-bottom: -18px;
}
.amount {
  color: #f56c6c;
  font-size: 18px;
  font-weight: 600;
}
.readonly-tip {
  margin-bottom: 16px;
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
.kpi__value--course {
  color: #67c23a;
}
.kpi__value--recharge {
  color: #e6a23c;
}
.kpi__value--total {
  color: #f56c6c;
}
.kpi__hint {
  color: #b1b3b8;
  font-size: 12px;
}
.records-card {
  margin-top: 4px;
}
</style>
