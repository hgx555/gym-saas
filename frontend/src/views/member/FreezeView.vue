<template>
  <div>
    <PageHeader
      title="会籍冻结"
      description="冻结期间暂停会籍，到期日按实际冻结天数顺延。每次 1~30 天，每年最多 3 次，区间不能重叠。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="9">
        <el-card shadow="never">
          <template #header><b>申请冻结</b></template>

          <el-form label-position="top">
            <el-form-item label="会员卡">
              <el-select v-model="form.memberCardId" placeholder="请选择会员卡" class="full-width">
                <el-option
                  v-for="card in cards"
                  :key="card.id"
                  :label="`${card.cardNo}（${cardCategoryLabel(card.category)}，到期 ${card.expireDate}）`"
                  :value="card.id"
                />
              </el-select>
            </el-form-item>

            <el-form-item label="开始日期">
              <el-date-picker
                v-model="form.startDate"
                type="date"
                placeholder="选择开始日期"
                format="YYYY-MM-DD"
                value-format="YYYY-MM-DD"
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
                class="full-width"
              />
            </el-form-item>

            <el-button
              type="primary"
              class="full-width"
              :loading="submitting"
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
            :title="`冻结 ${lastResult.days} 天成功`"
          >
            <template #default>
              <div>原到期日：{{ lastResult.oldExpireDate }}</div>
              <div>新到期日：{{ lastResult.newExpireDate }}</div>
              <div>本年度已用：{{ lastResult.usedThisYear }} / {{ lastResult.maxTimesPerYear }} 次</div>
            </template>
          </el-alert>

          <el-alert
            class="assumption-tip"
            type="info"
            :closable="false"
            show-icon
            title="审批流程"
            description="提交后为「待审批」，到期日不变；店长批准后才按实际天数顺延。被拒会记为「已拒绝」。"
          />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="15">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>我的冻结记录</b>
              <el-button link type="primary" @click="loadAll">刷新</el-button>
            </div>
          </template>

          <el-table :data="freezes" size="small" stripe empty-text="暂无冻结记录">
            <el-table-column label="卡号" width="100">
              <template #default="{ row }">{{ cardNo(row.memberCardId) }}</template>
            </el-table-column>
            <el-table-column prop="startDate" label="开始" width="110" />
            <el-table-column prop="endDate" label="结束" width="110" />
            <el-table-column prop="days" label="天数" width="70" align="center" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="statusTagType(row.status)" size="small">
                  {{ freezeStatusLabel(row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="申请时间" min-width="165">
              <template #default="{ row }">{{ formatDateTime(row.appliedAt) }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { listCards } from '../../api/card'
import { createFreeze, listFreezes } from '../../api/freeze'
import {
  cardCategoryLabel,
  formatDateTime
} from '../../utils/format'

const cards = ref([])
const freezes = ref([])
const submitting = ref(false)
const lastResult = ref(null)

const form = reactive({
  memberCardId: null,
  startDate: '',
  endDate: ''
})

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

function cardNo(cardId) {
  return cards.value.find((c) => c.id === cardId)?.cardNo || `#${cardId}`
}

async function loadAll() {
  try {
    // 会员不传 memberId，后端按登录态取本人；mock 同样处理
    const cardPage = await listCards({})
    cards.value = cardPage.items || []

    const histories = await Promise.all(
      cards.value.map((card) => listFreezes({ memberCardId: card.id }))
    )
    const merged = histories.flatMap((page, index) =>
      (page.items || []).map((row, rowIndex) => ({
        ...row,
        __key: `${cards.value[index].id}-${row.id}-${rowIndex}`
      }))
    )
    merged.sort((a, b) => b.id - a.id)
    freezes.value = merged
  } catch (e) {
    // 拦截器已提示
  }
}

async function submit() {
  if (!form.memberCardId || !form.startDate || !form.endDate) {
    ElMessage.warning('请选择会员卡与冻结起止日期')
    return
  }

  submitting.value = true
  lastResult.value = null
  try {
    const data = await createFreeze({
      memberCardId: form.memberCardId,
      startDate: form.startDate,
      endDate: form.endDate
    })
    lastResult.value = data
    ElMessage.success('申请已提交，等待店长审批')
    form.startDate = ''
    form.endDate = ''
    await loadAll()
  } finally {
    submitting.value = false
  }
}

onMounted(loadAll)
</script>

<style scoped>
.full-width {
  width: 100%;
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
