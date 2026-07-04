<template>
  <div class="ai-explanation-stream">
    <div v-if="error" class="ai-error">
      <span>{{ error }}</span>
      <AppButton variant="ghost" size="sm" @click="run">重试</AppButton>
    </div>
    <div v-else-if="!text && streaming" class="ai-pending">
      <span class="ai-pending-dot" aria-hidden="true" />
      AI 正在思考…
    </div>
    <MarkdownStream v-else :text="text" :streaming="streaming" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import AppButton from '@/components/AppButton.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import { useSseStream } from '@/composables/useSseStream'
import { aiExplanationStreamUrl } from '@/api/question'

const props = defineProps<{
  questionId: number
  userAnswer: string
}>()

const { streaming, start } = useSseStream()
const text = ref('')
const error = ref('')

function run(): void {
  text.value = ''
  error.value = ''
  start(aiExplanationStreamUrl(props.questionId), { userAnswer: props.userAnswer }, {
    onEvent(event, data) {
      if (event === 'cached') {
        text.value = data
      } else if (event === 'delta') {
        text.value += data
      } else if (event === 'error') {
        error.value = data || 'AI 服务暂不可用'
      }
    },
    onError(message) {
      if (!text.value) error.value = message
    },
  })
}

onMounted(run)
</script>

<style scoped>
.ai-explanation-stream {
  padding: 16px;
  border: 1px solid var(--border-200, #e2e9e7);
  border-radius: 10px;
  background: var(--bg-surface, #fff);
}

.ai-pending {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: var(--text-500, #6b807c);
}

.ai-pending-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--primary-500, #2a8074);
  animation: ai-pending-pulse 1s ease-in-out infinite;
}

@keyframes ai-pending-pulse {
  50% {
    opacity: 0.25;
    transform: scale(0.75);
  }
}

.ai-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 13px;
  color: var(--danger-600, #c4453b);
}
</style>
