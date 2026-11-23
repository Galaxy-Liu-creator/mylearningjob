<template>
  <div class="ai-explanation-stream">
    <div v-if="error" class="ai-error" role="alert">
      <span>{{ error }}</span>
      <span class="ai-error-actions">
        <AppButton v-if="needsConfig" variant="ghost" size="sm" @click="goToConfig">前往配置 API</AppButton>
        <AppButton variant="ghost" size="sm" @click="run">重试</AppButton>
      </span>
    </div>
    <div v-else-if="!text && streaming" class="ai-pending">
      <span class="ai-pending-dot" aria-hidden="true" />
      AI 正在思考…
    </div>
    <MarkdownStream v-else :text="text" />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppButton from '@/components/AppButton.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import { useSseStream } from '@/composables/useSseStream'
import { aiExplanationStreamUrl } from '@/api/question'

const props = defineProps<{
  questionId: number
  userAnswer: string
}>()

const route = useRoute()
const router = useRouter()
const { streaming, start } = useSseStream()
const text = ref('')
const error = ref('')

const needsConfig = computed(() =>
  /配置|API\s*密钥|供应商/.test(error.value),
)

function goToConfig(): void {
  const sid = route?.params?.subjectId
  if (sid) {
    void router.push({ path: `/subjects/${sid}/assistant`, query: { config: '1' } })
  } else {
    void router.push('/subjects')
  }
}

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
  padding: 16px 18px;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  background: var(--bg-page);
}

.ai-pending {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: var(--text-500);
}

.ai-pending-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--jade-600);
  box-shadow: 0 0 8px var(--jade-glow);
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
  flex-wrap: wrap;
  gap: 8px 12px;
  font-size: 13px;
  color: var(--danger-600, #c4453b);
}

.ai-error-actions {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}
</style>
