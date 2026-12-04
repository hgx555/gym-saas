<template>
  <el-skeleton :rows="4" animated />
</template>

<script setup>
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../stores/user'

/**
 * 根路径只做“按角色跳首页”。
 * 真正的权限判断在 router.beforeEach，进来时 user 已经补拉完成。
 */
const router = useRouter()
const userStore = useUserStore()

onMounted(() => {
  router.replace(userStore.homePath)
})
</script>
