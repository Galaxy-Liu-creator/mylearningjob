<script setup lang="ts">
import { RouterView, useRoute } from 'vue-router'
import LearningWorkspace from '@/components/LearningWorkspace.vue'
import LearningPageHeader from '@/components/LearningPageHeader.vue'
import '@/styles/operations.css'

const route = useRoute()
</script>

<template>
  <LearningWorkspace class="admin-scope" :flush="route.name === 'admin-categories'">
    <div class="admin-page-content" :class="{ 'admin-surface': !['import-preview', 'admin-categories'].includes(String(route.name)), 'is-directory': route.name === 'admin-categories' }">
      <LearningPageHeader v-if="!['import-preview', 'admin-categories'].includes(String(route.name))" :title="String(route.meta.title || '管理后台')" />
      <RouterView />
    </div>
  </LearningWorkspace>
</template>

<style>
/* Element Plus 主题变量覆盖：作用于后台容器 + teleport 到 body 的浮层 */
.admin-scope,
.el-overlay,
.el-popper,
.el-message,
.el-message-box,
.el-drawer,
.el-dialog {
  --el-color-primary: var(--primary-600);
  --el-color-primary-light-3: var(--primary-500);
  --el-color-primary-light-5: #7FB3AB;
  --el-color-primary-light-7: var(--primary-100);
  --el-color-primary-light-8: var(--primary-100);
  --el-color-primary-light-9: var(--primary-50);
  --el-color-primary-dark-2: var(--primary-700);
  --el-color-success: var(--success-600);
  --el-color-danger: var(--danger-600);
  --el-color-error: var(--danger-600);
  --el-color-warning: var(--warning-600);
  --el-text-color-primary: var(--text-900);
  --el-text-color-regular: var(--text-700);
  --el-text-color-secondary: var(--text-500);
  --el-border-color: var(--border-200);
  --el-border-color-light: var(--border-200);
  --el-border-color-lighter: var(--border-200);
  --el-border-radius-base: var(--radius-sm);
  --el-fill-color-light: var(--primary-50);
  --el-font-family: var(--font-body);
}

/* 表格规范：表头 bg-page 底 + text-500 12px 大写间隔字；行 hover primary-50 */
.admin-scope .el-table th.el-table__cell {
  background: var(--bg-page);
  color: var(--text-500);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.admin-scope .el-table .el-table__row:hover > td.el-table__cell {
  background: var(--primary-50);
}

.admin-scope .el-card,
.admin-scope .el-table {
  --el-table-border-color: var(--border-200);
  border-radius: var(--radius-lg);
}
</style>

<style scoped>
.admin-page-content { min-width: 0; width: 100%; max-width: 1480px; margin-inline: auto; }
.admin-page-content.is-directory { max-width: none; }
.admin-breadcrumb { display: flex; align-items: center; gap: 10px; color: var(--text-500); font-size: 13px; margin-bottom: 24px; }
.admin-breadcrumb strong { color: var(--text-900); font-weight: 600; }
</style>
