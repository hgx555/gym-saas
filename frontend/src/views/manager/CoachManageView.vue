<template>
  <div>
    <PageHeader
      title="教练管理"
      description="教练账号由店长创建，初始密码统一为 123456；店长可在此调整教练等级（初级/高级），等级会影响之后产生的上课提成系数。"
    >
      <template #actions>
        <el-button type="primary" @click="dialogVisible = true">添加教练</el-button>
      </template>
    </PageHeader>

    <el-card shadow="never">
      <el-table :data="coaches" size="small" stripe empty-text="还没有教练账号">
        <el-table-column prop="coachNo" label="教练号" width="100" />
        <el-table-column prop="name" label="姓名" width="120" />
        <el-table-column label="等级" width="100">
          <template #default="{ row }">
            <el-tag :type="row.level === 'SENIOR' ? 'warning' : 'info'" size="small">
              {{ row.level === 'SENIOR' ? '高级' : '初级' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="课时费" width="110" align="right">
          <template #default="{ row }">¥{{ formatMoney(row.hourlyFee) }}</template>
        </el-table-column>
        <el-table-column prop="phone" label="手机号" min-width="130" />
        <el-table-column prop="username" label="登录用户名" min-width="140" />
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button size="small" plain type="primary" @click="openLevel(row)">调整等级</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" title="添加教练" width="480px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="登录用户名" prop="username">
          <el-input v-model="form.username" placeholder="教练登录用，不能重复" />
        </el-form-item>
        <el-form-item label="教练姓名" prop="realName">
          <el-input v-model="form.realName" placeholder="真实姓名" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="form.phone" placeholder="可选" />
        </el-form-item>
        <el-form-item label="等级">
          <el-select v-model="form.level" class="full-width">
            <el-option label="初级（系数 1.0）" value="JUNIOR" />
            <el-option label="高级（系数 1.2）" value="SENIOR" />
          </el-select>
        </el-form-item>
        <el-form-item label="课时费（元）">
          <el-input-number v-model="form.hourlyFee" :min="0" :step="10" :precision="2" class="full-width" />
        </el-form-item>
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="初始密码"
          description="新教练的初始密码固定为 123456，请提醒教练登录后自行修改。"
        />
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">创建教练账号</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="levelDialog.visible" title="调整教练等级" width="420px" :close-on-click-modal="false">
      <el-alert
        v-if="levelDialog.coach"
        type="info"
        :closable="false"
        show-icon
        :title="`${levelDialog.coach.name}（${levelDialog.coach.coachNo}）当前等级：${levelDialog.coach.level === 'SENIOR' ? '高级' : '初级'}`"
      />
      <el-form label-position="top" class="level-form">
        <el-form-item label="调整为">
          <el-radio-group v-model="levelDialog.level">
            <el-radio label="JUNIOR">初级（系数 1.0）</el-radio>
            <el-radio label="SENIOR">高级（系数 1.2）</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-alert
          type="warning"
          :closable="false"
          show-icon
          title="历史提成不变，新等级从之后产生的上课提成开始生效。"
        />
      </el-form>
      <template #footer>
        <el-button @click="levelDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="levelDialog.saving" @click="saveLevel">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '../../components/PageHeader.vue'
import { createCoach, listCoaches, updateCoachLevel } from '../../api/coach'
import { formatMoney } from '../../utils/format'

const coaches = ref([])
const dialogVisible = ref(false)
const saving = ref(false)
const levelDialog = reactive({ visible: false, saving: false, coach: null, level: 'JUNIOR' })
const formRef = ref(null)

const form = reactive({
  username: '',
  realName: '',
  phone: '',
  level: 'JUNIOR',
  hourlyFee: 80
})

const rules = {
  username: [{ required: true, message: '请输入登录用户名', trigger: 'blur' }],
  realName: [{ required: true, message: '请输入教练姓名', trigger: 'blur' }]
}

async function load() {
  try {
    coaches.value = (await listCoaches()) || []
  } catch (e) {
    coaches.value = []
  }
}

async function save() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch (e) {
    return
  }

  saving.value = true
  try {
    const data = await createCoach({
      username: form.username.trim(),
      realName: form.realName.trim(),
      phone: form.phone || null,
      level: form.level,
      hourlyFee: form.hourlyFee
    })
    ElMessage.success(`教练 ${data.name} 创建成功，用户名 ${data.username}，初始密码 ${data.initialPassword}`)
    dialogVisible.value = false
    formRef.value.resetFields()
    form.hourlyFee = 80
    await load()
  } finally {
    saving.value = false
  }
}

function openLevel(row) {
  levelDialog.coach = row
  levelDialog.level = row.level === 'SENIOR' ? 'SENIOR' : 'JUNIOR'
  levelDialog.visible = true
}

async function saveLevel() {
  if (!levelDialog.coach) return
  levelDialog.saving = true
  try {
    await updateCoachLevel(levelDialog.coach.id, levelDialog.level)
    ElMessage.success(`已将 ${levelDialog.coach.name} 调整为${levelDialog.level === 'SENIOR' ? '高级' : '初级'}教练`)
    levelDialog.visible = false
    await load()
  } finally {
    levelDialog.saving = false
  }
}

onMounted(load)
</script>

<style scoped>
.full-width {
  width: 100%;
}
.level-form {
  margin-top: 16px;
}
</style>
