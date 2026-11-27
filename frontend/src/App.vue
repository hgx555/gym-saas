<template>
  <el-container class="layout">
    <el-header class="header">
      <div class="brand">健身房 SaaS 管理系统</div>
      <div class="hint">软件工程导论 · 实验 14</div>
    </el-header>
    <el-main>
      <router-view />
    </el-main>
  </el-container>
</template>

<script setup>
// 骨架阶段只有首页；后续由 C 同学按角色建路由与侧边栏
</script>

<style>
body {
  margin: 0;
  font-family: 'Microsoft YaHei', 'PingFang SC', sans-serif;
  background: #f5f7fa;
}
.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #1f2d3d;
  color: #fff;
}
.brand {
  font-size: 18px;
  font-weight: 600;
}
.hint {
  font-size: 13px;
  opacity: 0.7;
}
</style>
