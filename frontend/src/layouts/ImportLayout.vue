<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import AdminLayout from '@/layouts/AdminLayout.vue'
import StudyLayout from '@/layouts/StudyLayout.vue'
import AcademicWorkspaceShell from '@/components/AcademicWorkspaceShell.vue'
import { useUserStore } from '@/stores/user'

/**
 * 导入功能布局包装：
 * 管理员沿用后台布局，普通用户使用学习中心布局。
 * 题库共建面向全体用户，上传入口不再局限于管理后台。
 */
const userStore = useUserStore()
const route = useRoute()

const layout = computed(() => (userStore.isAdmin ? AdminLayout : StudyLayout))
</script>

<template>
  <AcademicWorkspaceShell v-if="route.name === 'import-upload'" mode="import">
    <RouterView />
  </AcademicWorkspaceShell>
  <component :is="layout" v-else />
</template>
