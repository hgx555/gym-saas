<template>
  <el-card shadow="never">
    <template #header>
      <b>骨架冒烟测试</b>
      <span class="sub">验证「浏览器 → Vite 代理 → Spring Boot → 统一响应体」整条链路</span>
    </template>

    <el-alert
      v-if="loadError"
      type="error"
      :closable="false"
      show-icon
      title="服务暂时无法连接"
      description="请确认 backend 已在 8080 端口启动（IDEA 运行 GymApplication 或 mvn spring-boot:run）"
    />

    <el-descriptions v-else-if="health" :column="2" border>
      <el-descriptions-item label="服务状态">{{ health.status === 'UP' ? '正常' : health.status }}</el-descriptions-item>
      <el-descriptions-item label="服务名">{{ health.app }}</el-descriptions-item>
      <el-descriptions-item label="服务器当前时间">
        {{ health.serverTime }}
        <el-tag v-if="health.clockMode === 'MOCK'" type="warning" size="small">模拟时间</el-tag>
      </el-descriptions-item>
      <el-descriptions-item label="时钟模式">{{ clockModeLabel(health.clockMode) }}</el-descriptions-item>
    </el-descriptions>

    <el-skeleton v-else :rows="3" animated />

    <div class="actions">
      <el-button type="primary" :loading="loading" @click="load">重新检查</el-button>
    </div>
  </el-card>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import request from '../api/request'
import { clockModeLabel } from '../utils/format'

const health = ref(null)
const loading = ref(false)
const loadError = ref(false)

async function load() {
  loading.value = true
  loadError.value = false
  try {
    health.value = await request.get('/health')
  } catch (e) {
    health.value = null
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.sub {
  margin-left: 12px;
  font-size: 12px;
  color: #909399;
}
.actions {
  margin-top: 16px;
}
</style>
