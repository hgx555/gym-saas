<template>
  <div>
    <PageHeader
      title="时间面板"
      description="全系统业务时间由后端 TimeService 统一提供；切到 mock 后，可约时段、取消判定、到期判断、提醒日期都会立即按固定时间计算。"
    >
      <template #actions>
        <el-tag :type="clock.mode === 'MOCK' ? 'warning' : 'success'">
          {{ clock.mode === 'MOCK' ? '当前：模拟时间' : '当前：真实时间' }}
        </el-tag>
      </template>
    </PageHeader>

    <el-row :gutter="16">
      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header><b>当前业务时间</b></template>
          <div class="now-value">{{ clock.currentTime || '—' }}</div>
          <div class="now-hint">顶部时间与所有业务判断共用这个值</div>
        </el-card>
      </el-col>

      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header><b>切换时间模式</b></template>

          <el-form label-position="top">
            <el-form-item label="模式">
              <el-radio-group v-model="mode">
                <el-radio value="REAL">真实时间（REAL）</el-radio>
                <el-radio value="MOCK">模拟时间（MOCK）</el-radio>
              </el-radio-group>
            </el-form-item>

            <el-form-item v-if="mode === 'MOCK'" label="固定时间">
              <el-date-picker
                v-model="fixedDatetime"
                type="datetime"
                format="YYYY-MM-DD HH:mm:ss"
                value-format="YYYY-MM-DD HH:mm:ss"
                placeholder="选择固定时间"
                class="full-width"
              />
            </el-form-item>

            <el-alert
              class="tip"
              type="warning"
              :closable="false"
              show-icon
              title="演示建议"
              description="V1~V13 建议固定在 2026-12-01 09:00:00，与 seed.sql 的时段和 MK0001 的到期日配套。"
            />

            <el-button
              type="primary"
              class="save-button"
              :loading="saving"
              @click="save"
            >
              保存时间设置
            </el-button>
          </el-form>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { getClock, setClock } from '../../api/system'

const clock = ref({ mode: 'MOCK', currentTime: '' })
const mode = ref('MOCK')
const fixedDatetime = ref('2026-12-01 09:00:00')
const saving = ref(false)

async function load() {
  try {
    const data = await getClock()
    clock.value = data
    mode.value = data.mode || 'MOCK'
    fixedDatetime.value = data.currentTime || fixedDatetime.value
  } catch (e) {
    // 拦截器已提示
  }
}

async function save() {
  if (mode.value === 'MOCK' && !fixedDatetime.value) {
    ElMessage.warning('模拟模式必须选择固定时间')
    return
  }

  try {
    await ElMessageBox.confirm(
      '修改当前时间会立即影响所有依赖时间的业务判断，确定保存吗？',
      '修改当前时间',
      { type: 'warning', confirmButtonText: '保存', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }

  saving.value = true
  try {
    const data = await setClock({
      mode: mode.value,
      fixedDatetime: fixedDatetime.value
    })
    clock.value = data
    ElMessage.success(`已切换为 ${data.mode}，当前时间 ${data.currentTime}`)
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.now-value {
  font-size: 28px;
  font-weight: 700;
  color: #409eff;
  font-variant-numeric: tabular-nums;
}
.now-hint {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
}
.full-width {
  width: 100%;
}
.tip {
  margin: 12px 0;
}
.save-button {
  margin-top: 4px;
}
</style>
