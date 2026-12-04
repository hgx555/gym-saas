<template>
  <div class="login-page">
    <el-card class="login-card" shadow="always">
      <div class="login-brand">
        <div class="login-brand__title">健身房 SaaS 管理系统</div>
        <div class="login-brand__sub">软件工程导论 · 实验 14 · 单店演示版</div>
      </div>

      <el-alert
        v-if="isMockMode"
        class="mock-tip"
        type="info"
        :closable="false"
        show-icon
        title="当前为前端 Mock 模式"
        description="四个演示账号密码均为 123456；切换 VITE_USE_MOCK=false 后连接真实后端。"
      />

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        class="login-form"
        @submit.prevent="submit"
      >
        <el-form-item label="用户名" prop="username">
          <el-input
            v-model="form.username"
            placeholder="请输入用户名"
            size="large"
            clearable
            autocomplete="username"
          />
        </el-form-item>

        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="请输入密码"
            size="large"
            show-password
            autocomplete="current-password"
            @keyup.enter="submit"
          />
        </el-form-item>

        <el-alert
          v-if="errorMessage"
          class="login-error"
          type="error"
          :closable="false"
          show-icon
          :title="errorMessage"
        />

        <el-button
          type="primary"
          size="large"
          class="login-button"
          :loading="userStore.loading"
          @click="submit"
        >
          登录
        </el-button>
      </el-form>

      <div class="demo-accounts">
        <div class="demo-accounts__title">演示账号（点击自动填入）</div>
        <div class="demo-accounts__list">
          <el-button
            v-for="account in demoAccounts"
            :key="account.username"
            size="small"
            plain
            @click="fillAccount(account)"
          >
            {{ account.label }} · {{ account.username }}
          </el-button>
        </div>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'
import { USE_MOCK } from '../config/env'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const isMockMode = USE_MOCK

const formRef = ref(null)
const form = reactive({
  username: '',
  password: ''
})
const errorMessage = ref('')

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

/**
 * 演示账号与后端 DataInitializer 对应：
 * manager / reception / coach / member，密码都是 123456。
 */
const demoAccounts = [
  { username: 'manager', password: '123456', label: '店长' },
  { username: 'reception', password: '123456', label: '前台' },
  { username: 'coach', password: '123456', label: '教练' },
  { username: 'member', password: '123456', label: '会员' }
]

function fillAccount(account) {
  form.username = account.username
  form.password = account.password
  errorMessage.value = ''
}

async function submit() {
  errorMessage.value = ''
  if (!formRef.value) return

  try {
    await formRef.value.validate()
  } catch (e) {
    return
  }

  try {
    await userStore.login({
      username: form.username,
      password: form.password
    })
    ElMessage.success(`欢迎，${userStore.displayName}`)
    // 如果有 redirect（例如被路由守卫拦下来的页面），登录后回去；否则去角色首页
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    router.replace(redirect || userStore.homePath)
  } catch (e) {
    // 请求拦截器已经弹过一次错误，这里再给表单内提示，方便截图/演示
    errorMessage.value = e?.message || '登录失败，请检查用户名和密码'
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: linear-gradient(135deg, #1f2d3d 0%, #2f4a66 55%, #4b6b8a 100%);
}
.login-card {
  width: 440px;
  max-width: 100%;
  border-radius: 12px;
}
.login-brand {
  text-align: center;
  margin-bottom: 18px;
}
.login-brand__title {
  font-size: 22px;
  font-weight: 700;
  color: #1f2d3d;
}
.login-brand__sub {
  margin-top: 6px;
  font-size: 12px;
  color: #909399;
}
.mock-tip {
  margin-bottom: 16px;
}
.login-form {
  margin-top: 4px;
}
.login-button {
  width: 100%;
}
.login-error {
  margin-bottom: 12px;
}
.demo-accounts {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed #dcdfe6;
}
.demo-accounts__title {
  font-size: 12px;
  color: #909399;
  margin-bottom: 8px;
}
.demo-accounts__list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
</style>
