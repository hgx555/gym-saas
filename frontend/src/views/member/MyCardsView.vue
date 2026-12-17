<template>
  <div>
    <PageHeader
      title="我的会员卡"
      description="查看本人名下会员卡的类型、状态、余额/次数与到期日；会籍冻结期间卡片显示为已冻结，解冻后恢复。"
    >
      <template #actions>
        <el-button link type="primary" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-row :gutter="16">
      <el-col :xs="12" :md="8">
        <el-card shadow="never" class="kpi">
          <div class="kpi__label">我的会员卡</div>
          <div class="kpi__value">{{ cards.length }} 张</div>
        </el-card>
      </el-col>
      <el-col :xs="12" :md="8">
        <el-card shadow="never" class="kpi">
          <div class="kpi__label">当前可用</div>
          <div class="kpi__value kpi__value--ok">{{ activeCount }} 张</div>
        </el-card>
      </el-col>
      <el-col :xs="24" :md="8">
        <el-card shadow="never" class="kpi">
          <div class="kpi__label">已冻结</div>
          <div class="kpi__value kpi__value--warn">{{ frozenCount }} 张</div>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never">
      <template #header><b>会员卡列表</b></template>
      <el-table :data="cards" size="small" stripe empty-text="您名下暂无会员卡">
        <el-table-column prop="cardNo" label="卡号" width="120" />
        <el-table-column label="卡种" min-width="150">
          <template #default="{ row }">{{ cardTypeName(row.cardTypeId) }}</template>
        </el-table-column>
        <el-table-column label="种类" width="100">
          <template #default="{ row }">{{ cardCategoryLabel(row.category) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ cardStatusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="到期日" width="120">
          <template #default="{ row }">{{ formatDate(row.expireDate) }}</template>
        </el-table-column>
        <el-table-column label="余额" width="120" align="right">
          <template #default="{ row }">
            {{ row.balance === null || row.balance === undefined ? '—' : `¥${formatMoney(row.balance)}` }}
          </template>
        </el-table-column>
        <el-table-column label="剩余次数" width="100" align="right">
          <template #default="{ row }">
            {{ row.remainTimes === null || row.remainTimes === undefined ? '—' : row.remainTimes }}
          </template>
        </el-table-column>
        <el-table-column label="消费折扣" width="100" align="center">
          <template #default="{ row }">{{ row.discountRate ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.category === 'VALUE'" link type="primary" @click="openLedger(row)">查看流水</el-button>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="ledgerDialog.visible" :title="`余额流水：${ledgerDialog.cardNo}`" width="720px">
      <el-table :data="ledgerDialog.rows" size="small" stripe empty-text="暂无余额流水" v-loading="ledgerDialog.loading">
        <el-table-column label="时间" width="165">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="类型" width="100">
          <template #default="{ row }">{{ balanceTypeLabel(row.type) }}</template>
        </el-table-column>
        <el-table-column label="变动" width="110" align="right">
          <template #default="{ row }">
            <span :class="Number(row.changeAmount) >= 0 ? 'plus' : 'minus'">
              {{ Number(row.changeAmount) >= 0 ? '+' : '' }}{{ formatMoney(row.changeAmount) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="变动后余额" width="120" align="right">
          <template #default="{ row }">¥{{ formatMoney(row.balanceAfter) }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import PageHeader from '../../components/PageHeader.vue'
import { listCards, listCardTypes } from '../../api/card'
import { cardLedger } from '../../api/recharge'
import { onCardChanged } from '../../utils/events'
import {
  balanceTypeLabel,
  cardCategoryLabel,
  cardStatusLabel,
  formatDate,
  formatDateTime,
  formatMoney
} from '../../utils/format'

const cards = ref([])
const cardTypes = ref([])
const ledgerDialog = reactive({ visible: false, loading: false, cardNo: '', rows: [] })

const activeCount = computed(() => cards.value.filter((c) => c.status === 'ACTIVE').length)
const frozenCount = computed(() => cards.value.filter((c) => c.status === 'FROZEN').length)

function cardTypeName(id) {
  return cardTypes.value.find((t) => t.id === id)?.name || '未知卡种'
}

function statusType(status) {
  return {
    ACTIVE: 'success',
    FROZEN: 'warning',
    EXPIRED: 'info',
    USED_UP: 'info',
    LOST: 'danger',
    REFUNDED: 'info',
    REPLACED: 'info',
    CANCELLED: 'info'
  }[status] || 'info'
}

async function load() {
  try {
    const [list, types] = await Promise.all([listCards({}), listCardTypes()])
    cards.value = list.items || []
    cardTypes.value = types || []
  } catch (e) {
    cards.value = []
  }
}

async function openLedger(card) {
  ledgerDialog.visible = true
  ledgerDialog.cardNo = card.cardNo
  ledgerDialog.rows = []
  ledgerDialog.loading = true
  try {
    ledgerDialog.rows = (await cardLedger(card.cardNo)) || []
  } catch (e) {
    ledgerDialog.rows = []
  } finally {
    ledgerDialog.loading = false
  }
}

let offCard = null
onMounted(() => {
  load()
  offCard = onCardChanged(load)
})
onBeforeUnmount(() => {
  if (offCard) offCard()
})
</script>

<style scoped>
.kpi {
  margin-bottom: 16px;
}
.kpi__label {
  color: #909399;
  font-size: 13px;
}
.kpi__value {
  font-size: 24px;
  font-weight: 600;
  margin-top: 6px;
  color: #409eff;
}
.kpi__value--ok {
  color: #67c23a;
}
.kpi__value--warn {
  color: #e6a23c;
}
.muted {
  color: #909399;
  font-size: 12px;
}
.plus {
  color: #67c23a;
}
.minus {
  color: #e6a23c;
}
</style>
