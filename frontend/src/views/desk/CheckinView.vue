<template>
  <div>
    <PageHeader
      title="前台核销入场"
      description="输入卡号，系统按卡类型扣次、扣款或不限次放行；重复提交由 Idempotency-Key 保证不重复扣减。"
    >
      <template #actions>
        <el-tag type="info">演示卡号：MK0001（储值卡，扣 80.00）</el-tag>
      </template>
    </PageHeader>

    <el-row :gutter="16">
      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header><b>核销</b></template>

          <!-- 权限矩阵：核销入场只有前台可写，店长只读 -->
          <el-alert
            v-if="!canOperate"
            type="info"
            :closable="false"
            show-icon
            title="店长只读"
            description="核销操作由前台执行；店长可以查看右侧入场流水。"
          />

          <el-form v-else label-position="top" @submit.prevent="submit">
            <el-form-item label="卡号">
              <el-input
                v-model="cardNo"
                placeholder="扫码或手动输入卡号"
                clearable
                size="large"
                @keyup.enter="submit"
              />
            </el-form-item>
            <el-button
              type="primary"
              size="large"
              :loading="loading"
              class="full-button"
              @click="submit"
            >
              核销入场
            </el-button>
          </el-form>

          <el-alert
            v-if="result"
            class="result-alert"
            :type="result.allowed ? 'success' : 'error'"
            :closable="false"
            show-icon
            :title="result.allowed ? '放行成功' : '拒绝放行'"
          >
            <template #default>
              <div class="result-message">{{ result.message }}</div>
              <div v-if="!result.allowed && result.reasonCode" class="result-code">
                原因码：{{ result.reasonCode }}
              </div>
              <el-tag v-if="result.duplicated" type="warning" size="small" class="dup-tag">
                重复提交，已返回首次结果
              </el-tag>
            </template>
          </el-alert>

          <el-descriptions v-if="result?.allowed" :column="2" border size="small">
            <el-descriptions-item label="会员">{{ result.memberName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="卡号">{{ result.cardNo || '—' }}</el-descriptions-item>
            <el-descriptions-item label="扣款金额">
              ¥{{ formatMoney(result.consumeAmount) }}
            </el-descriptions-item>
            <el-descriptions-item label="消费类型">
              {{ consumeTypeLabel(result.consumeType) }}
            </el-descriptions-item>
            <el-descriptions-item label="余额">
              {{ result.balance === null || result.balance === undefined ? '—' : `¥${formatMoney(result.balance)}` }}
            </el-descriptions-item>
            <el-descriptions-item label="剩余次数">
              {{ result.remainTimes === null || result.remainTimes === undefined ? '—' : result.remainTimes }}
            </el-descriptions-item>
            <el-descriptions-item label="核销时间" :span="2">
              {{ formatDateTime(result.checkinAt) }}
            </el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>最近入场流水</b>
              <el-button link type="primary" @click="loadCheckins">刷新</el-button>
            </div>
          </template>

          <el-table :data="checkins" size="small" stripe empty-text="暂无核销记录">
            <el-table-column label="时间" width="165">
              <template #default="{ row }">{{ formatDateTime(row.checkinAt) }}</template>
            </el-table-column>
            <el-table-column label="会员" width="100">
              <template #default="{ row }">{{ memberName(row.memberId) }}</template>
            </el-table-column>
            <el-table-column label="卡 ID" width="90">
              <template #default="{ row }">#{{ row.memberCardId }}</template>
            </el-table-column>
            <el-table-column label="类型" width="90">
              <template #default="{ row }">{{ consumeTypeLabel(row.consumeType) }}</template>
            </el-table-column>
            <el-table-column label="扣款" width="90" align="right">
              <template #default="{ row }">¥{{ formatMoney(row.consumeAmount) }}</template>
            </el-table-column>
            <el-table-column label="余额/次数" min-width="110" align="right">
              <template #default="{ row }">
                <span v-if="row.balanceAfter !== null && row.balanceAfter !== undefined">
                  ¥{{ formatMoney(row.balanceAfter) }}
                </span>
                <span v-else-if="row.timesAfter !== null && row.timesAfter !== undefined">
                  {{ row.timesAfter }} 次
                </span>
                <span v-else>—</span>
              </template>
            </el-table-column>
          </el-table>
          <div class="table-tip">
            后端 v1 的流水只返回会员/卡 id；如需显示卡号，可让 shxtts 在 records DTO 里补 cardNo。
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { checkin, listCheckins } from '../../api/card'
import { searchMembers } from '../../api/member'
import { useUserStore } from '../../stores/user'
import { formatDateTime, formatMoney } from '../../utils/format'

const userStore = useUserStore()
// 与 02-需求规格文档的角色矩阵一致：核销只有前台可执行，店长只读
const canOperate = computed(() => userStore.role === 'RECEPTION')

const cardNo = ref('MK0001')
const loading = ref(false)
const result = ref(null)
const checkins = ref([])
const memberMap = ref({})

function consumeTypeLabel(type) {
  return {
    TIMES: '扣次',
    BALANCE: '扣余额',
    UNLIMITED: '不限次'
  }[type] || type || '—'
}

function memberName(id) {
  return memberMap.value[id] || `#${id}`
}

/** 每次核销动作生成一个幂等键；真实后端用唯一索引兜底重复点击 */
function newIdempotencyKey() {
  if (window.crypto?.randomUUID) return window.crypto.randomUUID()
  return `checkin-${Date.now()}-${Math.random().toString(36).slice(2)}`
}

async function submit() {
  const no = cardNo.value.trim()
  if (!no) {
    ElMessage.warning('请先输入卡号')
    return
  }

  loading.value = true
  result.value = null
  try {
    const data = await checkin(no, newIdempotencyKey())
    result.value = { allowed: true, ...data }
    if (data.duplicated) {
      ElMessage.warning('重复提交：已返回首次核销结果')
    } else {
      ElMessage.success('放行成功')
    }
    await loadCheckins()
  } catch (e) {
    // 业务失败（40900/40400）由 request.js reject，body 里有 code 与 message
    result.value = {
      allowed: false,
      message: e?.message || '核销失败',
      reasonCode: e?.code
    }
  } finally {
    loading.value = false
  }
}

async function loadCheckins() {
  try {
    const page = await listCheckins({ page: 1, size: 10 })
    checkins.value = page.items || []
  } catch (e) {
    checkins.value = []
  }
}

async function loadMemberMap() {
  try {
    const page = await searchMembers('')
    const map = {}
    for (const member of page.items || []) map[member.id] = member.name
    memberMap.value = map
  } catch (e) {
    memberMap.value = {}
  }
}

onMounted(() => {
  loadCheckins()
  loadMemberMap()
})
</script>

<style scoped>
.full-button {
  width: 100%;
}
.result-alert {
  margin: 16px 0;
}
.result-message {
  margin-top: 4px;
  line-height: 1.6;
}
.result-code {
  margin-top: 4px;
  font-size: 12px;
  opacity: 0.8;
}
.dup-tag {
  margin-top: 8px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.table-tip {
  margin-top: 10px;
  font-size: 12px;
  color: #909399;
}
</style>
