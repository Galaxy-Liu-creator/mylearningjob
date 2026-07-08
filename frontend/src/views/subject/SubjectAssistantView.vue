<template>
  <div class="assistant-view">
    <header class="assistant-head">
      <h2 class="assistant-title">AI 助教</h2>
      <p class="assistant-sub">基于本学科已发布的学习资料回答，答案附引用来源，资料没有的不会瞎编。</p>
    </header>

    <!-- 对话记录 -->
    <div ref="threadRef" class="assistant-thread">
      <div v-if="turns.length === 0 && queue.length === 0" class="assistant-empty">
        <el-empty description="问点什么吧，例如：传输层和网络层的区别是什么？" :image-size="100" />
      </div>

      <div v-for="(turn, i) in turns" :key="i" class="turn">
        <div class="bubble bubble-user">
          <div class="bubble-text">{{ turn.question }}</div>
          <div v-if="turn.attachments.length" class="bubble-files">
            <span v-for="(a, ai) in turn.attachments" :key="ai" class="bubble-file">
              <component :is="a.kind === 'image' ? ImageIcon : FileText" :size="13" aria-hidden="true" />
              {{ a.name }}
            </span>
          </div>
        </div>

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
          <MarkdownStream v-else :text="turn.answer" />
        </div>
      </div>

      <!-- 排队中的消息（当前回答结束后自动依次发送） -->
      <div v-for="(m, qi) in queue" :key="'queued-' + qi" class="turn">
        <div class="bubble bubble-user bubble-queued">
          <div class="bubble-text">{{ m.question }}</div>
          <div v-if="m.attachments.length" class="bubble-files">
            <span v-for="(a, ai) in m.attachments" :key="ai" class="bubble-file">
              <component :is="a.kind === 'image' ? ImageIcon : FileText" :size="13" aria-hidden="true" />
              {{ a.name }}
            </span>
          </div>
          <div class="queued-meta">
            <span class="queued-tag">
              <Clock :size="12" aria-hidden="true" />
              排队中
            </span>
            <button type="button" class="queued-remove" @click="removeQueued(qi)">撤回</button>
          </div>
        </div>
      </div>
    </div>

    <!-- 输入区 -->
    <div class="assistant-composer">
      <div v-if="attachments.length || uploadingCount > 0" class="attach-list">
        <span v-for="(a, ai) in attachments" :key="a.url" class="attach-chip">
          <component :is="a.kind === 'image' ? ImageIcon : FileText" :size="14" aria-hidden="true" />
          <span class="attach-name" :title="a.name">{{ a.name }}</span>
          <span class="attach-size">{{ formatSize(a.size) }}</span>
          <button type="button" class="attach-remove" aria-label="移除附件" @click="removeAttachment(ai)">
            <X :size="13" aria-hidden="true" />
          </button>
        </span>
        <span v-for="n in uploadingCount" :key="'up-' + n" class="attach-chip attach-uploading">
          <span class="pending-dot" aria-hidden="true" /> 上传中…
        </span>
      </div>

      <div class="assistant-input">
        <button
          type="button"
          class="attach-btn"
          title="上传附件（文档 / 代码 / 图片）"
          aria-label="上传附件"
          @click="fileInputRef?.click()"
        >
          <Paperclip :size="18" :stroke-width="1.75" aria-hidden="true" />
        </button>
        <input
          ref="fileInputRef"
          type="file"
          class="attach-input"
          multiple
          :accept="ACCEPT_TYPES"
          @change="onFilesChosen"
        />
        <el-input
          v-model="draft"
          type="textarea"
          :rows="2"
          maxlength="1000"
          resize="none"
          :placeholder="streaming ? 'AI 正在回答，此时发送的消息会排队等待…' : '输入你的问题，Enter 发送，Shift+Enter 换行'"
          @keydown.enter.exact.prevent="send"
        />
        <AppButton variant="gold" :disabled="!draft.trim() || uploadingCount > 0" @click="send">
          <SendHorizonal :size="16" :stroke-width="1.75" aria-hidden="true" />
          {{ streaming ? '排队' : '提问' }}
        </AppButton>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Clock, FileText, Image as ImageIcon, Paperclip, SendHorizonal, X } from 'lucide-vue-next'
import AppButton from '@/components/AppButton.vue'
import MarkdownStream from '@/components/MarkdownStream.vue'
import { useSseStream } from '@/composables/useSseStream'
import {
  assistantAskUrl,
  uploadAssistantAttachment,
  type AskHistoryItem,
  type AssistantAttachment,
  type SnippetVO,
} from '@/api/assistant'

interface Turn {
  question: string
  attachments: AssistantAttachment[]
  answer: string
  sources: SnippetVO[]
  streaming: boolean
  error: string
}

/** 待发送消息（AI 回答期间提交的问题先入队，回答结束后自动发出） */
interface PendingMessage {
  question: string
  attachments: AssistantAttachment[]
}

const ACCEPT_TYPES = [
  '.md', '.markdown', '.txt', '.log', '.rtf',
  '.pdf', '.doc', '.docx', '.ppt', '.pptx', '.xls', '.xlsx', '.csv',
  '.c', '.h', '.cpp', '.hpp', '.cc', '.java', '.go', '.py', '.js', '.ts', '.jsx', '.tsx', '.vue',
  '.json', '.xml', '.yml', '.yaml', '.sql', '.sh', '.bat', '.html', '.css', '.kt', '.rs', '.rb', '.php', '.cs',
  '.png', '.jpg', '.jpeg', '.gif', '.webp',
].join(',')
const IMAGE_EXTENSIONS = new Set(['png', 'jpg', 'jpeg', 'gif', 'webp'])
const MAX_ATTACHMENTS = 5
const MAX_DOC_SIZE = 10 * 1024 * 1024
const MAX_IMAGE_SIZE = 5 * 1024 * 1024

const route = useRoute()
const router = useRouter()
const subjectId = computed(() => Number(route.params.subjectId))

const { streaming, start } = useSseStream()
const turns = reactive<Turn[]>([])
const queue = reactive<PendingMessage[]>([])
const draft = ref('')
const attachments = ref<AssistantAttachment[]>([])
const uploadingCount = ref(0)
const threadRef = ref<HTMLElement | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)

function send(): void {
  const question = draft.value.trim()
  if (!question || uploadingCount.value > 0) return
  const message: PendingMessage = { question, attachments: attachments.value.splice(0) }
  draft.value = ''

  // AI 正在回答：入队，当前回答结束后自动发送
  if (streaming.value) {
    queue.push(message)
    scrollToBottom()
    return
  }
  dispatch(message)
}

function dispatch(message: PendingMessage): void {
  // 最近 3 轮完整问答作为上下文
  const history: AskHistoryItem[] = turns
    .filter((t) => t.answer && !t.error)
    .slice(-3)
    .map((t) => ({ q: t.question, a: t.answer }))

  const turn = reactive<Turn>({
    question: message.question,
    attachments: message.attachments,
    answer: '',
    sources: [],
    streaming: true,
    error: '',
  })
  turns.push(turn)
  scrollToBottom()

  const body = {
    question: message.question,
    history,
    attachments: message.attachments.map((a) => ({ url: a.url, name: a.name })),
  }
  start(assistantAskUrl(subjectId.value), body, {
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
    onError(errMsg) {
      if (!turn.answer) turn.error = errMsg
    },
    onFinish() {
      turn.streaming = false
      scrollToBottom()
      flushQueue()
    },
  })
}

/** 当前回答结束后自动发送下一条排队消息 */
function flushQueue(): void {
  const next = queue.shift()
  if (next) dispatch(next)
}

function removeQueued(index: number): void {
  queue.splice(index, 1)
}

async function onFilesChosen(e: Event): Promise<void> {
  const input = e.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''

  for (const file of files) {
    if (attachments.value.length + uploadingCount.value >= MAX_ATTACHMENTS) {
      ElMessage.warning(`单条消息最多 ${MAX_ATTACHMENTS} 个附件`)
      break
    }
    const ext = file.name.slice(file.name.lastIndexOf('.') + 1).toLowerCase()
    const maxSize = IMAGE_EXTENSIONS.has(ext) ? MAX_IMAGE_SIZE : MAX_DOC_SIZE
    if (file.size > maxSize) {
      ElMessage.warning(`${file.name} 超过 ${formatSize(maxSize)} 限制`)
      continue
    }
    uploadingCount.value++
    try {
      attachments.value.push(await uploadAssistantAttachment(file))
    } catch {
      // 业务错误已由 axios 拦截器统一提示
    } finally {
      uploadingCount.value--
    }
  }
}

function removeAttachment(index: number): void {
  attachments.value.splice(index, 1)
}

function formatSize(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1)}MB`
  return `${Math.max(1, Math.round(bytes / 1024))}KB`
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
}

.bubble-text {
  white-space: pre-wrap;
}

/* 消息附带的附件 */
.bubble-files {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}

.bubble-file {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 240px;
  padding: 2px 8px;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.65);
  font-size: 12px;
  color: var(--text-700, #3d5450);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 排队中的消息：置灰 + 排队标识（回答结束后自动发送） */
.bubble-queued {
  opacity: 0.72;
  border: 1px dashed var(--primary-500, #2a8074);
}

.queued-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 8px;
}

.queued-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--primary-700, #1f6f63);
}

.queued-remove {
  border: none;
  background: none;
  padding: 0;
  font-size: 12px;
  color: var(--text-500);
  cursor: pointer;
}

.queued-remove:hover {
  color: var(--danger-600, #c4453b);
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

.assistant-composer {
  padding-top: 16px;
  border-top: 1px solid var(--border-200);
}

/* 待发送附件条 */
.attach-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}

.attach-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 280px;
  padding: 4px 10px;
  border: 1px solid var(--border-200);
  border-radius: 999px;
  background: var(--primary-50, #eef6f4);
  font-size: 12px;
  color: var(--text-900);
}

.attach-name {
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.attach-size {
  color: var(--text-500);
}

.attach-remove {
  display: inline-flex;
  align-items: center;
  border: none;
  background: none;
  padding: 0;
  color: var(--text-500);
  cursor: pointer;
}

.attach-remove:hover {
  color: var(--danger-600, #c4453b);
}

.attach-uploading {
  color: var(--text-500);
}

.assistant-input {
  display: flex;
  align-items: flex-end;
  gap: 12px;
}

.attach-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border: 1px solid var(--border-200);
  border-radius: 10px;
  background: var(--bg-surface, #fff);
  color: var(--text-500);
  cursor: pointer;
  transition: border-color 0.15s, color 0.15s;
}

.attach-btn:hover {
  border-color: var(--primary-500);
  color: var(--primary-700);
}

.attach-input {
  display: none;
}

.assistant-input :deep(.el-textarea__inner) {
  border-radius: 10px;
}
</style>
