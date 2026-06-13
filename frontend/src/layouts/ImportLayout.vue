<script setup lang="ts">
import { computed } from 'vue'
import AdminLayout from '@/layouts/AdminLayout.vue'
import StudyLayout from '@/layouts/StudyLayout.vue'
import { useUserStore } from '@/stores/user'

/**
 * 导入功能布局包装：
 * 管理员沿用后台布局，普通用户使用学习中心布局。
 * 题库共建面向全体用户，上传入口不再局限于管理后台。
 */
const userStore = useUserStore()

const layout = computed(() => (userStore.isAdmin ? AdminLayout : StudyLayout))
</script>

<template>
  <component :is="layout" />
</template>
