<template>
  <div class="assistant-view">
    <header class="assistant-head">
      <h2 class="assistant-title">AI 助教</h2>
      <p class="assistant-sub">基于本学科已发布的学习资料回答，答案附引用来源，资料没有的不会瞎编。</p>
    </header>

    <!-- 对话记录 -->
    <div ref="threadRef" class="assistant-thread">
      <div v-if="turns.length === 0" class="assistant-empty">
        <el-empty description="问点什么吧，例如：传输层和网络层的区别是什么？" :image-size="100" />
      </div>

      <div v-for="(turn, i) in turns" :key="i" class="turn">
        <div class="bubble bubble-user">{{ turn.question }}</div>

        <div class="bubble bubble-ai">
          <!-- 引用来源卡 -->
          <div v-if="turn.sources.length" class="sources">
            <button
              v-for="(s, idx) in turn.sources"
              :key="idx"
              type="button"
              class="source-card"
              :title="s.text"
              @click="openSource(s)"
            >
              <span class="source-no">[{{ idx + 1 }}]</span>
              <span class="source-title">{{ s.title }}</span>
              <span class="source-type">{{ s.sourceType === 'BLOCK' ? '知识板块' : '文档片段' }}</span>
            </button>
          </div>

          <div v-if="turn.error" class="turn-error">{{ turn.error }}</div>
          <div v-else-if="!turn.answer && turn.streaming" class="turn-pending">
            <span class="pending-dot" aria-hidden="true" /> 检索资料并思考中…
          </div>
          <MarkdownStream v-else :text="turn.answer" :streaming="turn.streaming" />
        </div>
      </div>
    </div>

    <!-- 输入区 -->
    <div class="assistant-input">
      <el-input
        v-model="draft"
        type="textarea"
        :rows="2"
        maxlength="1000"
        resize="none"
        placeholder="输入你的问题，Enter 发送，Shift+Enter 换行"
        :disabled="streaming"
        @keydown.enter.exact.prevent="send"
      />
      <AppButton variant="gold" :disabled="streaming || !draft.trim()" @click="send">
        <SendHorizonal :size="16" :stroke-width="1.75" aria-hidden="true" />
        提问
      </AppButton>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { SendHorizonal } from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import { useSseStream } from '@/composables/useSseStream'
import { assistantAskUrl, type AskHistoryItem, type SnippetVO } from '@/api/assistant'

interface Turn {
  question: string
  answer: string
  sources: SnippetVO[]
  streaming: boolean
  error: string
}

const route = useRoute()
const router = useRouter()
const subjectId = computed(() => Number(route.params.subjectId))

const { streaming, start } = useSseStream()
const turns = reactive<Turn[]>([])
const draft = ref('')
const threadRef = ref<HTMLElement | null>(null)

function send(): void {
  const question = draft.value.trim()
  if (!question || streaming.value) return
  draft.value = ''

  // 最近 3 轮完整问答作为上下文
  const history: AskHistoryItem[] = turns
    .filter((t) => t.answer && !t.error)
    .slice(-3)
    .map((t) => ({ q: t.question, a: t.answer }))

  const turn = reactive<Turn>({ question, answer: '', sources: [], streaming: true, error: '' })
  turns.push(turn)
  scrollToBottom()

  start(assistantAskUrl(subjectId.value), { question, history }, {
    onEvent(event, data) {
      if (event === 'sources') {
        try {
          turn.sources = JSON.parse(data) as SnippetVO[]
        } catch {
          turn.sources = []
        }
      } else if (event === 'delta') {
        turn.answer += data
        scrollToBottom()
      } else if (event === 'answer') {
        turn.answer = data
      } else if (event === 'error') {
        turn.error = data || 'AI 服务暂不可用，请稍后重试'
      }
    },
    onError(message) {
      if (!turn.answer) turn.error = message
    },
    onFinish() {
      turn.streaming = false
      scrollToBottom()
    },
  })
}

/** 知识板块可跳转到所属资源详情 */
function openSource(s: SnippetVO): void {
  if (s.sourceType === 'BLOCK' && s.resourceId) {
    router.push(`/subjects/${subjectId.value}/resources/${s.resourceId}`)
  }
}

function scrollToBottom(): void {
  nextTick(() => {
    threadRef.value?.scrollTo({ top: threadRef.value.scrollHeight, behavior: 'smooth' })
  })
}
</script>

<style scoped>
.assistant-view {
  display: flex;
  flex-direction: column;
  max-width: 860px;
  margin: 0 auto;
  min-height: calc(100vh - 320px);
}

.assistant-head {
  padding-bottom: 16px;
  border-bottom: 1px solid var(--border-200);
}

.assistant-title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--text-900);
}

.assistant-sub {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--text-500);
}

.assistant-thread {
  flex: 1;
  overflow-y: auto;
  padding: 20px 4px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.assistant-empty {
  padding: 40px 0;
}

.turn {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.bubble {
  border-radius: 12px;
  padding: 12px 16px;
  max-width: 92%;
}

.bubble-user {
  align-self: flex-end;
  background: var(--primary-100, #dcebe8);
  color: var(--text-900);
  font-size: 14px;
  white-space: pre-wrap;
}

.bubble-ai {
  align-self: flex-start;
  width: 92%;
  background: var(--bg-surface, #fff);
  border: 1px solid var(--border-200);
}

/* 引用来源卡 */
.sources {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
  padding-bottom: 12px;
  border-bottom: 1px dashed var(--border-200);
}

.source-card {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 4px 10px;
  border: 1px solid var(--border-200);
  border-radius: 999px;
  background: var(--primary-50, #eef6f4);
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.15s;
}

.source-card:hover {
  border-color: var(--primary-500);
}

.source-no {
  font-weight: 700;
  color: var(--primary-700);
}

.source-title {
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-900);
}

.source-type {
  color: var(--text-500);
}

.turn-pending {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: var(--text-500);
}

.pending-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--primary-500);
  animation: assistant-pulse 1s ease-in-out infinite;
}

@keyframes assistant-pulse {
  50% {
    opacity: 0.25;
    transform: scale(0.75);
  }
}

.turn-error {
  font-size: 13px;
  color: var(--danger-600, #c4453b);
}

.assistant-input {
  display: flex;
  align-items: flex-end;
  gap: 12px;
  padding-top: 16px;
  border-top: 1px solid var(--border-200);
}

.assistant-input :deep(.el-textarea__inner) {
  border-radius: 10px;
}
</style>
