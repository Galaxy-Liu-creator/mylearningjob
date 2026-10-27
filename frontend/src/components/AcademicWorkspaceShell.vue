<script setup lang="ts">
import LearningWorkspace from '@/components/LearningWorkspace.vue'

defineProps<{ mode: 'import' | 'profile' }>()
</script>

<template>
  <LearningWorkspace flush :class="`workspace-${mode}`">
    <slot />
  </LearningWorkspace>
</template>
