<template>
  <div>
    <PageHeader
      title="办卡"
      description="先搜索并选择会员，再选择卡种；卡种参数在办卡时快照进会员卡，后续改配置不影响老卡。"
    ></PageHeader>

    <el-row :gutter="16">
      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header><b>选择会员</b></template>

          <div class="search-bar">
            <el-input
              v-model="keyword"
              placeholder="会员号 / 姓名 / 手机号"
              clearable
              @keyup.enter="loadMembers"
            />
            <el-button type="primary" @click="loadMembers">搜索</el-button>
          </div>

          <el-table
            :data="members"
            size="small"
            stripe
            highlight-current-row
            empty-text="没有匹配的会员"
            @row-click="selectMember"
          >
            <el-table-column prop="memberNo" label="会员号" width="100" />
            <el-table-column prop="name" label="姓名" width="90" />
            <el-table-column prop="phone" label="手机号" min-width="120" />
            <el-table-column prop="gender" label="性别" width="70" />
            <el-table-column label="操作" width="90">
              <template #default="{ row }">
                <el-button link type="primary" @click.stop="selectMember(row)">
                  选择
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-alert
            v-if="selectedMember"
            class="selected-tip"
            type="success"
            :closable="false"
            show-icon
            :title="`已选择：${selectedMember.name}（${selectedMember.memberNo}）`"
          />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header><b>选择卡种并办卡</b></template>

          <el-form label-position="top">
            <el-form-item label="卡种">
              <el-select v-model="selectedCardTypeId" placeholder="请选择卡种" class="full-width">
                <el-option
                  v-for="type in cardTypes"
                  :key="type.id"
                  :label="`${type.name}（${cardCategoryLabel(type.category)}）`"
                  :value="type.id"
                />
              </el-select>
            </el-form-item>

            <el-descriptions v-if="selectedCardType" :column="2" border size="small">
              <el-descriptions-item label="价格">
                ¥{{ formatMoney(selectedCardType.price) }}
              </el-descriptions-item>
              <el-descriptions-item label="有效天数">
                {{ selectedCardType.validDays ?? '—' }} 天
              </el-descriptions-item>
              <el-descriptions-item label="总次数">
                {{ selectedCardType.totalTimes ?? '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="折扣">
                {{ selectedCardType.discountRate }}
              </el-descriptions-item>
              <el-descriptions-item label="单次标价">
                {{ selectedCardType.singlePrice ? `¥${formatMoney(selectedCardType.singlePrice)}` : '—' }}
              </el-descriptions-item>
            </el-descriptions>

            <!-- 售卡教练（可选）：用于计算销售提成 -->
            <el-form-item label="售卡教练（可选，触发销售提成）">
              <el-select v-model="coachId" clearable placeholder="不指定则不计销售提成" class="full-width">
                <el-option
                  v-for="coach in coachOptions"
                  :key="coach.id"
                  :label="`${coach.name}（${coach.level === 'SENIOR' ? '高级' : '初级'}）`"
                  :value="coach.id"
                />
              </el-select>
            </el-form-item>

            <el-button
              type="primary"
              class="full-width create-button"
              :loading="creating"
              :disabled="!selectedMember || !selectedCardTypeId"
              @click="create"
            >
              确认办卡
            </el-button>
          </el-form>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" class="card-list">
      <template #header>
        <div class="card-header">
          <b>{{ selectedMember ? `${selectedMember.name} 的会员卡` : '会员卡列表' }}</b>
          <el-button
            link
            type="primary"
            :disabled="!selectedMember"
            @click="loadCards"
          >
            刷新
          </el-button>
        </div>
      </template>

      <el-alert
        v-if="!selectedMember"
        type="info"
        :closable="false"
        show-icon
        title="请先选择会员"
        description="在上方搜索并选择会员后，这里会显示该会员的会员卡。"
      />

      <el-table v-else :data="cards" size="small" stripe empty-text="该会员暂无会员卡">
        <el-table-column prop="cardNo" label="卡号" width="110" />
        <el-table-column label="卡种" min-width="150">
          <template #default="{ row }">{{ cardTypeName(row.cardTypeId) }}</template>
        </el-table-column>
        <el-table-column label="类型" width="90">
          <template #default="{ row }">{{ cardCategoryLabel(row.category) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'warning'" size="small">
              {{ cardStatusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="到期日" width="110">
          <template #default="{ row }">{{ formatDate(row.expireDate) }}</template>
        </el-table-column>
        <el-table-column label="余额" width="100" align="right">
          <template #default="{ row }">
            {{ row.balance === null ? '—' : `¥${formatMoney(row.balance)}` }}
          </template>
        </el-table-column>
        <el-table-column label="剩余次数" width="100" align="right">
          <template #default="{ row }">
            {{ row.remainTimes === null ? '—' : row.remainTimes }}
          </template>
        </el-table-column>
      </el-table>
    </el-card>

  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { createCard, listCardTypes, listCards } from '../../api/card'
import { searchMembers } from '../../api/member'
import { onCardChanged } from '../../utils/events'
import { coachOptions, loadCoachOptions } from '../../utils/coaches'
import {
  cardCategoryLabel,
  cardStatusLabel,
  formatDate,
  formatMoney
} from '../../utils/format'

const keyword = ref('')
const members = ref([])
const cardTypes = ref([])
const cards = ref([])
const selectedMember = ref(null)
const selectedCardTypeId = ref(null)
const coachId = ref(null)
const creating = ref(false)

const selectedCardType = computed(() =>
  cardTypes.value.find((type) => type.id === selectedCardTypeId.value)
)

function cardTypeName(cardTypeId) {
  return cardTypes.value.find((t) => t.id === cardTypeId)?.name || '未知卡种'
}

async function loadMembers() {
  try {
    const page = await searchMembers(keyword.value.trim())
    members.value = page.items || []
  } catch (e) {
    members.value = []
  }
}

async function loadCardTypes() {
  try {
    cardTypes.value = await listCardTypes()
  } catch (e) {
    cardTypes.value = []
  }
}

async function loadCards() {
  if (!selectedMember.value) {
    cards.value = []
    return
  }
  try {
    const page = await listCards({ memberId: selectedMember.value.id })
    cards.value = page.items || []
  } catch (e) {
    cards.value = []
  }
}

function selectMember(member) {
  selectedMember.value = member
  loadCards()
}

async function create() {
  if (!selectedMember.value || !selectedCardTypeId.value) {
    ElMessage.warning('请先选择会员和卡种')
    return
  }

  creating.value = true
  try {
    const card = await createCard({
      memberId: selectedMember.value.id,
      cardTypeId: selectedCardTypeId.value,
      coachId: coachId.value || null
    })
    ElMessage.success(`办卡成功：${card.cardNo}`)
    selectedCardTypeId.value = null
    coachId.value = null
    await loadCards()
  } finally {
    creating.value = false
  }
}

let offCard = null
onMounted(() => {
  loadMembers()
  loadCardTypes()
  loadCoachOptions(true)
  offCard = onCardChanged(() => {
    if (selectedMember.value) loadCards()
  })
})
onBeforeUnmount(() => {
  if (offCard) offCard()
})
</script>

<style scoped>
.search-bar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}
.selected-tip {
  margin-top: 12px;
}
.full-width {
  width: 100%;
}
.create-button {
  margin-top: 16px;
}
.card-list {
  margin-top: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
