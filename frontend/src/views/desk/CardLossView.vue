<template>
  <div>
    <PageHeader
      title="挂失与补卡"
      description="挂失后原卡置 LOST 停止使用；补卡按原卡类型签发新卡号，继承余额/次数/折扣/到期日，原卡置 REPLACED。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header><b>办理</b></template>
          <el-form label-position="top">
            <el-form-item label="卡号">
              <el-input v-model="cardNo" placeholder="如 MK0001" />
            </el-form-item>
            <el-form-item label="原因">
              <el-input v-model="reason" placeholder="如：卡片丢失 / 磁条损坏" />
            </el-form-item>
            <el-button type="warning" :loading="busy" @click="loss">挂失</el-button>
            <el-button type="primary" :loading="busy" @click="replace">补卡</el-button>
          </el-form>

          <el-alert v-if="lastNew" class="tip" type="success" :closable="false" show-icon
                    :title="`补卡成功：新卡 ${lastNew.cardNo}，余额 ${lastNew.balance ?? 0}，剩余次数 ${lastNew.remainTimes ?? '-'}，到期 ${lastNew.expireDate}`" />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>补卡记录</b>
              <el-button link type="primary" @click="load">刷新</el-button>
            </div>
          </template>
          <el-table :data="rows" size="small" stripe empty-text="暂无补卡记录">
            <el-table-column prop="id" label="单号" width="70" />
            <el-table-column prop="oldCardId" label="原卡ID" width="90" />
            <el-table-column prop="newCardId" label="新卡ID" width="90" />
            <el-table-column prop="memberId" label="会员" width="80" />
            <el-table-column prop="reason" label="原因" min-width="140" show-overflow-tooltip />
            <el-table-column label="时间" width="165">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { listReplacements, replaceCard, reportLoss } from '../../api/loss'
import { onCardChanged } from '../../utils/events'
import { formatDateTime } from '../../utils/format'

const cardNo = ref('')
const reason = ref('')
const rows = ref([])
const busy = ref(false)
const lastNew = ref(null)

async function load() {
  try {
    rows.value = (await listReplacements()) || []
  } catch (e) {
    rows.value = []
  }
}

async function loss() {
  if (!cardNo.value) return ElMessage.warning('请输入卡号')
  await ElMessageBox.confirm(`确认对卡 ${cardNo.value} 办理挂失？挂失后原卡不能使用。`, '挂失', { type: 'warning' })
  busy.value = true
  try {
    const card = await reportLoss(cardNo.value, reason.value)
    ElMessage.success(`已挂失，卡状态 ${card.status}`)
    await load()
  } finally {
    busy.value = false
  }
}

async function replace() {
  if (!cardNo.value) return ElMessage.warning('请输入卡号')
  busy.value = true
  try {
    lastNew.value = await replaceCard(cardNo.value, reason.value)
    ElMessage.success('补卡成功')
    await load()
  } finally {
    busy.value = false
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
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.tip {
  margin-top: 12px;
}
</style>
