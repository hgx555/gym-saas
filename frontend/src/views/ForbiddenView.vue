<template>
  <div class="result-page">
    <el-result
      icon="warning"
      title="无操作权限"
      sub-title="当前账号没有访问该页面的权限，请切换到有权限的账号或联系店长。"
    >
      <template #extra>
        <el-button type="primary" @click="goHome">回到我的首页</el-button>
      </template>
    </el-result>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'
import { useUserStore } from '../stores/user'

const router = useRouter()
const userStore = useUserStore()

function goHome() {
  router.replace(userStore.isLoggedIn ? userStore.homePath : '/login')
}
</script>

<style scoped>
.result-page {
  min-height: 60vh;
  display: flex;
  align-items: center;
  justify-content: center;
}
</style>
