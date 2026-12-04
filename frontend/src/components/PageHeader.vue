<template>
  <div class="page-header">
    <div class="page-header__text">
      <h2>{{ title }}</h2>
      <p v-if="description">{{ description }}</p>
    </div>
    <div class="page-header__actions">
      <slot name="actions" />
    </div>
  </div>
</template>

<script setup>
/**
 * 页面统一标题区。
 * 用法：
 *   <PageHeader title="核销入场" description="输入卡号...">
 *     <template #actions>右侧按钮</template>
 *   </PageHeader>
 */
defineProps({
  title: { type: String, required: true },
  description: { type: String, default: '' }
})
</script>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}
.page-header__text h2 {
  margin: 0;
  font-size: 20px;
  color: #303133;
}
.page-header__text p {
  margin: 6px 0 0;
  color: #909399;
  font-size: 13px;
  line-height: 1.6;
}
.page-header__actions {
  flex-shrink: 0;
}
</style>
