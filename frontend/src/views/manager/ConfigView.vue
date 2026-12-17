<template>
  <div>
    <PageHeader
      title="参数配置"
      description="折扣、提成比例、教练系数、心率上限集中放 sys_config；修改只影响新业务，历史提成与旧卡不回溯。"
    />

    <el-row :gutter="16">
      <el-col :xs="24" :md="14">
        <el-card shadow="never" v-loading="loading">
          <template #header><b>业务参数</b></template>

          <el-form label-position="top">
            <el-form-item label="销售提成比例（sale_rate）">
              <el-input-number v-model="form.saleRate" :min="0.01" :max="1" :step="0.01" :precision="2" />
              <span class="hint">例如 0.05 = 5%</span>
            </el-form-item>

            <el-form-item label="初级教练课时费系数（JUNIOR）">
              <el-input-number v-model="form.juniorCoefficient" :min="0.1" :max="5" :step="0.1" :precision="1" />
            </el-form-item>

            <el-form-item label="高级教练课时费系数（SENIOR）">
              <el-input-number v-model="form.seniorCoefficient" :min="0.1" :max="5" :step="0.1" :precision="1" />
            </el-form-item>

            <el-form-item label="储值卡消费折扣（CARD.VALUE_DISCOUNT）">
              <el-input-number v-model="form.valueDiscount" :min="0.01" :max="1" :step="0.01" :precision="2" />
              <span class="hint">仅影响之后新办的储值卡每次核销扣款（标价×折扣），不改变办卡售价/储值余额；已办卡按办卡时快照不变</span>
            </el-form-item>

            <el-form-item label="体测心率上限（hr_limit）">
              <el-input-number v-model="form.hrLimit" :min="30" :max="220" :step="1" />
              <span class="hint">超过该值生成建议；默认 100</span>
            </el-form-item>

            <el-form-item label="每年最多冻结次数">
              <el-input-number v-model="form.freezeMaxTimes" :min="1" :max="10" :step="1" />
            </el-form-item>

            <el-form-item label="开课前多少小时取消可退课时">
              <el-input-number v-model="form.cancelFreeHours" :min="0" :max="72" :step="1" />
            </el-form-item>

            <el-button type="primary" :loading="saving" @click="save">保存配置</el-button>
          </el-form>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header><b>说明</b></template>
          <el-alert
            type="warning"
            :closable="false"
            show-icon
            title="折扣只影响新办卡"
            description="储值卡折扣在办卡时快照进会员卡；修改只影响之后新办的卡，已办卡（如 MK0001）折扣不变。"
          />
          <el-alert
            class="tip"
            type="info"
            :closable="false"
            show-icon
            title="历史数据不回溯"
            description="提成落库时已固化 coefficient 与 amount；改系数后历史提成不变。"
          />
          <el-alert
            class="tip"
            type="info"
            :closable="false"
            show-icon
            title="保存即生效"
            description="保存会写入 sys_config 并记录审计日志；修改只影响之后的业务。"
          />
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { getConfig, updateConfig } from '../../api/config'

const loading = ref(false)
const saving = ref(false)

const form = reactive({
  saleRate: 0.05,
  juniorCoefficient: 1.0,
  seniorCoefficient: 1.2,
  valueDiscount: 0.8,
  hrLimit: 100,
  freezeMaxTimes: 3,
  cancelFreeHours: 2
})

function findValue(items, key, fallback) {
  const item = items.find((i) => i.key === key)
  return item ? item.value : fallback
}

async function load() {
  loading.value = true
  try {
    const data = await getConfig()
    const items = data.items || []
    form.saleRate = Number(findValue(items, 'COMMISSION.SALES_RATE', 0.05))
    form.juniorCoefficient = Number(findValue(items, 'COMMISSION.COEF.JUNIOR', 1.0))
    form.seniorCoefficient = Number(findValue(items, 'COMMISSION.COEF.SENIOR', 1.2))
    form.valueDiscount = Number(findValue(items, 'CARD.VALUE_DISCOUNT', 0.8))
    form.hrLimit = Number(findValue(items, 'BODYTEST.HEART_RATE_UPPER', 100))
    form.freezeMaxTimes = Number(findValue(items, 'FREEZE.MAX_TIMES_PER_YEAR', 3))
    form.cancelFreeHours = Number(findValue(items, 'BOOKING.CANCEL_FREE_HOURS', 2))
  } finally {
    loading.value = false
  }
}

async function save() {
  try {
    await ElMessageBox.confirm(
      '保存后仅影响新业务，历史提成与已办卡不回溯。确定保存吗？',
      '保存配置',
      { type: 'warning', confirmButtonText: '保存', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }

  saving.value = true
  try {
    await updateConfig([
      { key: 'COMMISSION.SALES_RATE', value: String(form.saleRate) },
      { key: 'COMMISSION.COEF.JUNIOR', value: String(form.juniorCoefficient) },
      { key: 'COMMISSION.COEF.SENIOR', value: String(form.seniorCoefficient) },
      { key: 'CARD.VALUE_DISCOUNT', value: String(form.valueDiscount) },
      { key: 'BODYTEST.HEART_RATE_UPPER', value: String(form.hrLimit) },
      { key: 'FREEZE.MAX_TIMES_PER_YEAR', value: String(form.freezeMaxTimes) },
      { key: 'BOOKING.CANCEL_FREE_HOURS', value: String(form.cancelFreeHours) }
    ])
    ElMessage.success('配置已保存，仅影响新业务')
    await load()
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.hint {
  margin-left: 10px;
  color: #909399;
  font-size: 12px;
}
.tip {
  margin-top: 12px;
}
</style>
