<template>
  <router-view />
</template>

<script setup>
/**
 * 根组件只留 router-view。
 * 登录页在 /login，业务页面统一由 MainLayout 包一层侧边栏与顶栏。
 */
</script>

<style>
html,
body,
#app {
  height: 100%;
  margin: 0;
}
* {
  box-sizing: border-box;
}
body {
  font-family: 'Microsoft YaHei', 'PingFang SC', 'Helvetica Neue', Arial, sans-serif;
  background: #f5f7fa;
  color: #303133;
}
</style>
