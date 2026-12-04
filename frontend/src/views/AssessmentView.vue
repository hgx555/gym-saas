<template>
  <div>
    <PageHeader
      title="体测档案"
      description="心率超过上限（默认 100）时生成预设建议，并标注“非诊疗意见”；附件必须通过 300 秒临时签名链接打开。"
    >
      <template #actions>
        <el-tag type="info">心率 101 出建议 · 90 不出</el-tag>
      </template>
    </PageHeader>

    <el-alert
      v-if="!isStaff"
      type="info"
      :closable="false"
      show-icon
      title="会员只读"
      description="会员只能查看本人体测档案；录入由教练或前台完成。"
    />

    <el-row :gutter="16">
      <el-col v-if="isStaff" :xs="24" :md="8">
        <el-card shadow="never">
          <template #header><b>录入体测</b></template>

          <el-form label-position="top">
            <el-form-item label="会员 ID">
              <el-input-number v-model="form.memberId" :min="1" :controls="false" class="full-width" />
            </el-form-item>
            <el-form-item label="体测日期">
              <el-date-picker
                v-model="form.testDate"
                type="date"
                format="YYYY-MM-DD"
                value-format="YYYY-MM-DD"
                class="full-width"
              />
            </el-form-item>
            <el-form-item label="心率（30~220）">
              <el-input-number
                v-model="form.heartRate"
                :min="30"
                :max="220"
                class="full-width"
              />
            </el-form-item>
            <el-form-item label="附件（可选，≤5 MB）">
              <el-upload
                ref="uploadRef"
                :auto-upload="false"
                :limit="1"
                :on-change="onFileChange"
                :on-remove="onFileRemove"
                :on-exceed="onFileExceed"
              >
                <el-button>选择文件</el-button>
                <template #tip>
                  <div class="upload-tip">图片/PDF，单文件 ≤5 MB；不选也可以只录心率。</div>
                </template>
              </el-upload>
            </el-form-item>
            <el-button type="primary" class="full-width" :loading="submitting" @click="submit">
              保存体测
            </el-button>
          </el-form>

          <el-alert
            class="tip"
            type="warning"
            :closable="false"
            show-icon
            title="演示提示"
            description="会员 ID 1 = 张三；输入 101 或 90 可分别验证“出建议/不出建议”。"
          />
        </el-card>
      </el-col>

      <el-col :xs="24" :md="isStaff ? 16 : 24">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <b>体测记录</b>
              <el-button link type="primary" @click="loadAssessments">刷新</el-button>
            </div>
          </template>

          <!-- 后端列表接口对员工要求显式 memberId；会员不传时返回本人 -->
          <el-form v-if="isStaff" inline class="member-filter">
            <el-form-item label="会员 ID">
              <el-input-number
                v-model="filterMemberId"
                :min="1"
                :controls="false"
                style="width: 110px"
                @change="loadAssessments"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" plain @click="loadAssessments">查询该会员</el-button>
            </el-form-item>
          </el-form>

          <el-table :data="assessments" size="small" stripe empty-text="暂无体测档案">
            <el-table-column label="体测日期" width="110">
              <template #default="{ row }">{{ formatDate(row.testDate) }}</template>
            </el-table-column>
            <el-table-column label="会员" width="90">
              <template #default="{ row }">{{ memberName(row.memberId) }}</template>
            </el-table-column>
            <el-table-column prop="heartRate" label="心率" width="70" align="center" />
            <el-table-column prop="adviceText" label="建议" min-width="200" show-overflow-tooltip>
              <template #default="{ row }">
                <span v-if="row.adviceText">{{ row.adviceText }}</span>
                <el-tag v-else type="info" size="small">无建议</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="建议时心率" width="110" align="center">
              <template #default="{ row }">
                {{ row.adviceHrSnapshot ?? '—' }}
              </template>
            </el-table-column>
            <el-table-column label="操作" width="210">
              <template #default="{ row }">
                <el-button
                  link
                  type="primary"
                  :disabled="!row.objectKey"
                  @click="openAttachment(row)"
                >
                  附件
                </el-button>
                <el-button link @click="showHistory(row)">历史</el-button>
                <el-button v-if="isStaff" link type="warning" @click="revise(row)">
                  修改心率
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="attachment.visible" title="附件临时链接" width="560px">
      <el-descriptions :column="1" border size="small">
        <el-descriptions-item label="文件名">{{ attachment.fileName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="签名链接">
          <el-link :href="attachment.signedUrl" target="_blank" type="primary">
            {{ attachment.signedUrl }}
          </el-link>
        </el-descriptions-item>
        <el-descriptions-item label="有效期">
          {{ attachment.expiresInSeconds }} 秒
        </el-descriptions-item>
      </el-descriptions>
      <el-alert
        class="tip"
        type="info"
        :closable="false"
        show-icon
        title="Mock 说明"
        description="当前链接是前端 mock 的形状；真实链接由后端调用 OBS SDK 生成，300 秒后失效。"
      />
    </el-dialog>

    <el-dialog v-model="history.visible" title="建议与版本历史" width="720px">
      <el-table :data="history.rows" size="small" stripe empty-text="暂无历史">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column label="体测日期" width="110">
          <template #default="{ row }">{{ formatDate(row.testDate) }}</template>
        </el-table-column>
        <el-table-column prop="heartRate" label="心率" width="70" align="center" />
        <el-table-column prop="adviceText" label="建议" min-width="260" show-overflow-tooltip />
        <el-table-column label="建议时心率" width="110" align="center">
          <template #default="{ row }">{{ row.adviceHrSnapshot ?? '—' }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '../components/PageHeader.vue'
import {
  createAssessment,
  getAssessmentHistory,
  getAttachmentUrl,
  listAssessments,
  reviseAssessment
} from '../api/assessment'
import { searchMembers } from '../api/member'
import { useUserStore } from '../stores/user'
import { formatDate } from '../utils/format'

const userStore = useUserStore()
const isStaff = userStore.role !== 'MEMBER'
const memberId = userStore.user?.memberId || null

const assessments = ref([])
const memberMap = ref({})
const submitting = ref(false)
const uploadRef = ref(null)
const filterMemberId = ref(1)

const form = reactive({
  memberId: 1,
  testDate: '2026-12-01',
  heartRate: 101
})
const selectedFile = ref(null)

const attachment = reactive({
  visible: false,
  signedUrl: '',
  fileName: '',
  expiresInSeconds: 300
})

const history = reactive({
  visible: false,
  rows: []
})

function memberName(id) {
  return memberMap.value[id] || `#${id}`
}

function onFileChange(file) {
  selectedFile.value = file.raw || null
}

function onFileRemove() {
  selectedFile.value = null
}

function onFileExceed() {
  ElMessage.warning('只能选择一个附件')
}

async function loadAssessments() {
  try {
    // 会员不传 memberId，后端按登录态取本人；员工必须传 memberId
    const params = isStaff
      ? { memberId: filterMemberId.value }
      : memberId
        ? { memberId }
        : {}
    const page = await listAssessments(params)
    assessments.value = page.items || []
  } catch (e) {
    assessments.value = []
  }
}

async function loadMemberMap() {
  if (!isStaff) return
  try {
    const page = await searchMembers('')
    const map = {}
    for (const member of page.items || []) map[member.id] = member.name
    memberMap.value = map
  } catch (e) {
    memberMap.value = {}
  }
}

async function submit() {
  if (!form.memberId || !form.testDate || !form.heartRate) {
    ElMessage.warning('请填写会员、体测日期与心率')
    return
  }

  submitting.value = true
  try {
    const data = await createAssessment({
      memberId: form.memberId,
      testDate: form.testDate,
      heartRate: form.heartRate,
      file: selectedFile.value
    })
    ElMessage.success(data.adviceText ? '已录入，并生成建议' : '已录入，无需生成建议')
    selectedFile.value = null
    uploadRef.value?.clearFiles()
    filterMemberId.value = form.memberId
    await loadAssessments()
  } finally {
    submitting.value = false
  }
}

async function revise(row) {
  try {
    const { value } = await ElMessageBox.prompt(
      `当前心率 ${row.heartRate}，请输入新心率（30~220）。修改会生成新版本，旧建议保留。`,
      '修改心率',
      {
        inputPattern: /^(?:[3-9]\d|1\d\d|2[01]\d|220)$/,
        inputErrorMessage: '心率需在 30~220 之间',
        confirmButtonText: '保存',
        cancelButtonText: '取消'
      }
    )
    await reviseAssessment(row.id, Number(value))
    ElMessage.success('已生成新版本，旧记录保留')
    await loadAssessments()
  } catch (e) {
    // 用户取消或接口失败
  }
}

async function showHistory(row) {
  try {
    history.rows = await getAssessmentHistory(row.id)
    history.visible = true
  } catch (e) {
    // 拦截器已提示
  }
}

async function openAttachment(row) {
  try {
    const data = await getAttachmentUrl(row.id)
    attachment.signedUrl = data.signedUrl
    attachment.fileName = data.fileName
    attachment.expiresInSeconds = data.expiresInSeconds || 300
    attachment.visible = true
  } catch (e) {
    // 拦截器已提示
  }
}

onMounted(() => {
  loadAssessments()
  loadMemberMap()
})
</script>

<style scoped>
.full-width {
  width: 100%;
}
.tip {
  margin-top: 14px;
}
.upload-tip {
  font-size: 12px;
  color: #909399;
  margin-top: 6px;
}
.member-filter {
  margin-bottom: 6px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
