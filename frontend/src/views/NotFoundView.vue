<template>
  <div class="result-page">
    <el-result
      icon="info"
      title="页面不存在"
      sub-title="地址可能写错了，或者页面还没实现。"
    >
      <template #extra>
        <el-button type="primary" @click="goHome">回到首页</el-button>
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
