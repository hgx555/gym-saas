<template>
  <el-container class="layout">
    <!-- 左侧导航：菜单按当前角色过滤，真正的权限校验在 router.beforeEach -->
    <el-aside width="220px" class="aside">
      <div class="brand">
        <div class="brand__title">健身房 SaaS</div>
        <div class="brand__sub">单店管理系统</div>
      </div>

      <el-menu
        :default-active="route.path"
        router
        class="menu"
        background-color="#1f2d3d"
        text-color="#c0c4cc"
        active-text-color="#ffd04b"
      >
        <el-menu-item-group
          v-for="group in menuGroups"
          :key="group.title"
          :title="group.title"
        >
          <el-menu-item v-for="item in group.items" :key="item.path" :index="item.path">
            {{ item.title }}
          </el-menu-item>
        </el-menu-item-group>
      </el-menu>

      <div class="aside__footer">{{ currentRoleText(userStore.role) }}</div>
    </el-aside>

    <el-container>
      <el-header class="header">
        <div class="header__left">
          <h1>{{ pageTitle }}</h1>
        </div>

        <div class="header__right">
          <!-- 当前时间来自后端 TimeService；mock 模式下会显示“模拟时间” -->
          <div class="clock">
            <span class="clock__label">当前时间</span>
            <span class="clock__value">{{ clock.currentTime || '—' }}</span>
            <el-tag v-if="clock.mode === 'MOCK'" type="warning" size="small">
              模拟时间
            </el-tag>
          </div>

          <el-dropdown @command="handleCommand">
            <span class="user">
              {{ userStore.displayName || '未登录' }}
              <el-tag :type="roleTagType(userStore.role)" size="small">
                {{ roleLabel(userStore.role) }}
              </el-tag>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="main">
        <!-- 门店停业横幅：所有角色可见，数据来自 /api/store-status -->
        <el-alert
          v-if="storeClosed"
          class="closure-alert"
          type="error"
          :closable="false"
          show-icon
          :title="`门店停业中：${closureText}`"
        />
        <el-alert
          v-else-if="closureUpcoming"
          class="closure-alert"
          type="warning"
          :closable="false"
          show-icon
          :title="`停业预告：${closureUpcomingText}`"
        />
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useUserStore } from '../stores/user'
import { currentRoleText, menusForRole } from '../config/menu'
import { formatDateTime, roleLabel, roleTagType } from '../utils/format'
import { getHealth } from '../api/system'
import { storeStatus } from '../api/store'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const menuGroups = computed(() => menusForRole(userStore.role))
const pageTitle = computed(() => route.meta.title || '工作台')

// 门店停业状态：进布局时取一次，切页面时刷新（停业公告可能刚发布）
const storeClosed = ref(false)
const closureText = ref('')
const closureUpcoming = ref(false)
const closureUpcomingText = ref('')

async function loadStoreStatus() {
  try {
    const data = await storeStatus()
    storeClosed.value = Boolean(data.closed)
    const current = data.current
    closureText.value = current
      ? `${current.startDate} ~ ${current.endDate}${current.reason ? '（' + current.reason + '）' : ''}`
      : ''
    closureUpcoming.value = Boolean(data.upcoming)
    const up = data.upcoming
    closureUpcomingText.value = up
      ? `${up.startDate} ~ ${up.endDate}${up.reason ? '（' + up.reason + '）' : ''}`
      : ''
  } catch (e) {
    storeClosed.value = false
    closureUpcoming.value = false
  }
}

const clock = ref({ mode: '', currentTime: '' })
let timer = null

/**
 * 顶部时间。
 * 用公开的 /api/health：后端 ClockController 类上有 @RequireRole(MANAGER)，
 * 非店长访问 /admin/clock 会 403；/health 返回 serverTime 与 clockMode。
 * 时间面板本身仍走 /admin/clock。
 */
async function loadClock() {
  try {
    const health = await getHealth()
    clock.value = {
      mode: health.clockMode || '',
      currentTime: formatDateTime(health.serverTime)
    }
  } catch (e) {
    // 请求拦截器已经提示错误，这里保持页面可用即可
    clock.value = { mode: '', currentTime: '' }
  }
}

onMounted(() => {
  loadClock()
  loadStoreStatus()
  timer = window.setInterval(loadClock, 30000)
})

// 每次切换页面刷新一次停业状态（发布/撤销后立刻生效）
watch(() => route.fullPath, loadStoreStatus)

onBeforeUnmount(() => {
  if (timer) window.clearInterval(timer)
})

async function handleCommand(command) {
  if (command !== 'logout') return
  try {
    await ElMessageBox.confirm('确定退出当前账号吗？', '退出登录', {
      type: 'warning',
      confirmButtonText: '退出',
      cancelButtonText: '取消'
    })
    userStore.logout()
    router.replace('/login')
  } catch (e) {
    // 用户取消，不处理
  }
}
</script>

<style scoped>
.layout {
  height: 100vh;
}
.aside {
  display: flex;
  flex-direction: column;
  background: #1f2d3d;
  color: #fff;
}
.brand {
  padding: 20px 18px 14px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}
.brand__title {
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 1px;
}
.brand__sub {
  margin-top: 4px;
  font-size: 12px;
  color: #8a94a6;
}
.menu {
  flex: 1;
  overflow-y: auto;
  border-right: none;
}
.aside__footer {
  padding: 12px 18px;
  font-size: 12px;
  color: #8a94a6;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
}
.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 64px;
  background: #fff;
  border-bottom: 1px solid #ebeef5;
}
.header__left h1 {
  margin: 0;
  font-size: 18px;
  color: #303133;
}
.header__right {
  display: flex;
  align-items: center;
  gap: 24px;
}
.clock {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}
.clock__label {
  color: #909399;
}
.clock__value {
  color: #303133;
  font-variant-numeric: tabular-nums;
}
.user {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  color: #303133;
  font-size: 14px;
}
.closure-alert {
  margin-bottom: 12px;
}

.main {
  padding: 20px;
  background: #f5f7fa;
  overflow-y: auto;
}
:deep(.el-menu-item-group__title) {
  color: #8a94a6;
  font-size: 12px;
}
</style>
