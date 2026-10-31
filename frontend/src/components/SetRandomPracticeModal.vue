<script setup lang="ts">
import ConfirmModal from '@/components/ConfirmModal.vue'
import SetRandomPracticeConfig from '@/components/SetRandomPracticeConfig.vue'
import type { QuestionSetVO, QuestionType, QuestionTypeCountVO } from '@/types/api'
withDefaults(defineProps<{ open: boolean; set: QuestionSetVO | null; typeCounts: QuestionTypeCountVO[]; loading?: boolean; starting?: boolean }>(), { loading: false, starting: false })
const emit = defineEmits<{ close: []; start: [config: { count: number; types: QuestionType[] }] }>()
</script>
<template>
  <ConfirmModal :open="open" :title="set?.name || '配置随机练习'" :loading="starting" @cancel="emit('close')">
    <SetRandomPracticeConfig :open="open" :set="set" :type-counts="typeCounts" :loading="loading" :starting="starting" @close="emit('close')" @start="emit('start', $event)" />
    <template #actions><span /></template>
  </ConfirmModal>
</template>
