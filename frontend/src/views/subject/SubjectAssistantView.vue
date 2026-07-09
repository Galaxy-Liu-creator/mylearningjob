<template>
  <div class="assistant-view">
    <header class="assistant-head">
      <div class="head-text">
        <h2 class="assistant-title">AI 助教</h2>
        <p class="assistant-sub">优先依据本学科的学习资料与题库回答并附引用来源；资料没有的也会回答，但会注明未引用学科资料。</p>
      </div>

      <div ref="headActionsRef" class="head-actions">
        <button type="button" class="new-chat-btn" @click="newChat">
          <MessageSquarePlus :size="15" :stroke-width="1.75" aria-hidden="true" />
          新对话
        </button>
        <button
          type="button"
          class="history-btn"
          :class="{ 'is-open': panelOpen }"
          title="历史会话"
          aria-label="历史会话"
          @click="togglePanel"
        >
          <History :size="17" :stroke-width="1.75" aria-hidden="true" />
        </button>

        <!-- 历史会话面板 -->
        <Transition name="panel">
          <div v-if="panelOpen" class="session-panel" role="menu" aria-label="历史会话列表">
            <div class="panel-head">
              <span class="panel-title">历史会话</span>
              <span v-if="sessions.length" class="panel-count">{{ sessions.length }}</span>
            </div>

            <div v-if="sessions.length === 0" class="panel-empty">暂无历史会话</div>

            <div v-else class="session-list">
              <div
                v-for="s in sessions"
                :key="s.id"
                class="session-item"
                :class="{ 'is-active': s.id === sessionId }"
              >
                <template v-if="editingId === s.id">
                  <input
                    ref="renameInputRef"
                    v-model="editingTitle"
                    class="rename-input"
                    maxlength="50"
                    @keydown.enter.prevent="confirmRename(s)"
                    @keydown.esc="editingId = null"
                    @blur="confirmRename(s)"
                  />
                </template>
                <template v-else>
                  <button type="button" class="session-main" @click="openSession(s)">
                    <span class="session-title">{{ s.title }}</span>
                    <span class="session-time">{{ formatTime(s.updatedAt) }}</span>
                  </button>
                  <span class="session-ops">
                    <button type="button" class="op-btn" title="重命名" aria-label="重命名会话" @click.stop="startRename(s)">
                      <Pencil :size="14" aria-hidden="true" />
                    </button>
                    <button type="button" class="op-btn op-danger" title="删除" aria-label="删除会话" @click.stop="confirmDelete(s)">
                      <Trash2 :size="14" aria-hidden="true" />
                    </button>
                  </span>
                </template>
              </div>
            </div>
          </div>
        </Transition>
      </div>
    </header>

    <!-- 对话记录 -->
    <div ref="threadRef" class="assistant-thread">
      <div v-if="turns.length === 0 && queue.length === 0 && !loadingSession" class="assistant-empty">
        <el-empty description="问点什么吧，例如：传输层和网络层的区别是什么？" :image-size="100" />
      </div>

      <div v-if="loadingSession" class="thread-loading">
        <span class="pending-dot" aria-hidden="true" /> 加载会话…
      </div>

      <div v-for="(turn, i) in turns" :key="i" class="turn">
        <div v-if="turn.time" class="turn-time">{{ turn.time }}</div>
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
              <span class="source-type">{{ sourceTypeLabel(s.sourceType) }}</span>
            </button>
          </div>

          <div v-if="turn.error && !turn.answer" class="turn-error">{{ turn.error }}</div>
          <div v-else-if="!turn.answer && turn.streaming" class="turn-pending">
            <span class="pending-dot" aria-hidden="true" /> 检索资料并思考中…
          </div>
          <template v-else>
            <MarkdownStream :text="turn.answer" />
            <!-- 中途出错：保留已流出的部分答案，错误提示附在下方 -->
            <div v-if="turn.error" class="turn-error turn-error-after">回答中断：{{ turn.error }}</div>
          </template>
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

    <!-- 输入区：附件、输入框、发送统一在一个圆角容器内（Google AI Studio 风格） -->
    <div class="composer">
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

      <el-input
        v-model="draft"
        type="textarea"
        :autosize="{ minRows: 1, maxRows: 8 }"
        maxlength="1000"
        resize="none"
        class="composer-input"
        :placeholder="streaming ? 'AI 正在回答，此时发送的消息会排队等待…' : '输入你的问题…'"
        @keydown.enter.exact="onEnterKey"
      />

      <div class="composer-bar">
        <button
          type="button"
          class="composer-attach"
          title="上传附件（文档 / 代码 / 图片）"
          aria-label="上传附件"
          @click="fileInputRef?.click()"
        >
          <Plus :size="19" :stroke-width="2" aria-hidden="true" />
        </button>
        <input
          ref="fileInputRef"
          type="file"
          class="attach-input"
          multiple
          :accept="ACCEPT_TYPES"
          @change="onFilesChosen"
        />
        <span class="composer-hint">Enter 发送 · Shift+Enter 换行</span>
        <button
          type="button"
          class="composer-send"
          :disabled="!draft.trim() || uploadingCount > 0 || loadingSession"
          @click="send"
        >
          <SendHorizonal :size="15" :stroke-width="2" aria-hidden="true" />
          {{ streaming ? '排队' : '发送' }}
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Clock,
  FileText,
  History,
  Image as ImageIcon,
  MessageSquarePlus,
  Pencil,
  Plus,
  SendHorizonal,
  Trash2,
  X,
} from 'lucide-vue-next'
import MarkdownStream from '@/components/MarkdownStream.vue'
import { useSseStream } from '@/composables/useSseStream'
import {
  assistantAskUrl,
  deleteAssistantSession,
  fetchAssistantSessions,
  fetchSessionMessages,
  renameAssistantSession,
  uploadAssistantAttachment,
  type AskHistoryItem,
  type AssistantAttachment,
  type QaHistoryItem,
  type QaSessionVO,
  type SnippetVO,
} from '@/api/assistant'

interface Turn {
  question: string
  attachments: AssistantAttachment[]
  answer: string
  sources: SnippetVO[]
  streaming: boolean
  error: string
  /** 历史消息的时间标签（当次会话的新消息不显示） */
  time?: string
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

const { streaming, start, abort } = useSseStream()
const turns = reactive<Turn[]>([])
const queue = reactive<PendingMessage[]>([])
const draft = ref('')
const attachments = ref<AssistantAttachment[]>([])
const uploadingCount = ref(0)
const threadRef = ref<HTMLElement | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)

// ---- 历史会话 ----

/** 当前会话 id；null 表示新会话（首问由后端创建并经 session 事件回传） */
const sessionId = ref<number | null>(null)
const sessions = ref<QaSessionVO[]>([])
const panelOpen = ref(false)
const loadingSession = ref(false)
const editingId = ref<number | null>(null)
const editingTitle = ref('')
const headActionsRef = ref<HTMLElement | null>(null)
const renameInputRef = ref<HTMLInputElement[] | null>(null)

async function refreshSessions(): Promise<void> {
  try {
    sessions.value = await fetchAssistantSessions(subjectId.value)
  } catch {
    // 拦截器已提示，不阻塞提问
  }
}

/** 对话区代次：每次重置递增，用于丢弃在途会话加载的过期响应 */
let conversationSeq = 0

/** 清空对话区回到初始态（新对话/切换会话/切换学科共用），并使在途加载失效 */
function resetConversation(): void {
  conversationSeq++
  abort()
  queue.splice(0)
  turns.splice(0)
  sessionId.value = null
  loadingSession.value = false
}

function togglePanel(): void {
  panelOpen.value = !panelOpen.value
  editingId.value = null
  if (panelOpen.value) refreshSessions()
}

/** 切换到某个历史会话：载入其消息，之后的提问续写该会话 */
async function openSession(s: QaSessionVO): Promise<void> {
  panelOpen.value = false
  if (s.id === sessionId.value && !loadingSession.value) return
  resetConversation()
  const seq = conversationSeq
  sessionId.value = s.id
  loadingSession.value = true
  try {
    const items = await fetchSessionMessages(subjectId.value, s.id)
    if (seq !== conversationSeq) return // 期间已切走（换会话/新对话/切学科）：丢弃过期响应
    turns.push(...items.map(toTurn))
    scrollToBottom(false)
  } catch {
    if (seq === conversationSeq) sessionId.value = null
  } finally {
    if (seq === conversationSeq) loadingSession.value = false
  }
}

/** 新会话：清空对话区，首问发出后由后端创建会话 */
function newChat(): void {
  panelOpen.value = false
  resetConversation()
  attachments.value = []
}

function startRename(s: QaSessionVO): void {
  editingId.value = s.id
  editingTitle.value = s.title
  nextTick(() => renameInputRef.value?.[0]?.focus())
}

async function confirmRename(s: QaSessionVO): Promise<void> {
  if (editingId.value !== s.id) return
  editingId.value = null
  const title = editingTitle.value.trim()
  if (!title || title === s.title) return
  try {
    await renameAssistantSession(subjectId.value, s.id, title)
    s.title = title
  } catch {
    // 拦截器已提示
  }
}

async function confirmDelete(s: QaSessionVO): Promise<void> {
  try {
    await ElMessageBox.confirm('删除后该会话的全部问答记录将无法恢复。', '删除会话', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deleteAssistantSession(subjectId.value, s.id)
    sessions.value = sessions.value.filter((x) => x.id !== s.id)
    ElMessage.success('会话已删除')
    // 删的是当前会话：回到新会话空状态
    if (sessionId.value === s.id) newChat()
  } catch {
    // 拦截器已提示
  }
}

function toTurn(item: QaHistoryItem): Turn {
  return {
    question: item.question,
    attachments: [],
    answer: item.answer || '',
    sources: item.sources || [],
    streaming: false,
    error: '',
    time: formatTime(item.createdAt),
  }
}

/** "2026-07-08T09:30:12" / "2026-07-08 09:30:12" → "07-08 09:30" */
function formatTime(iso: string): string {
  if (!iso || iso.length < 16) return ''
  return iso.slice(5, 16).replace('T', ' ')
}

/** 点击面板外部关闭 */
function onDocClick(e: MouseEvent): void {
  if (!panelOpen.value) return
  if (headActionsRef.value && !headActionsRef.value.contains(e.target as Node)) {
    panelOpen.value = false
    editingId.value = null
  }
}

function onDocKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && panelOpen.value) {
    panelOpen.value = false
    editingId.value = null
  }
}

onMounted(() => {
  refreshSessions()
  document.addEventListener('click', onDocClick)
  document.addEventListener('keydown', onDocKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onDocKeydown)
})

// 同组件实例切换学科时重置会话并重新加载会话列表
watch(subjectId, (id) => {
  // 路由离开本页时 params.subjectId 变 undefined → NaN，此时不应发请求
  if (!Number.isFinite(id)) return
  resetConversation()
  attachments.value = []
  draft.value = ''
  sessions.value = []
  panelOpen.value = false
  refreshSessions()
})

// ---- 提问 / 消息队列 ----

/** Enter 发送；输入法组词态的 Enter 是选字确认，不触发发送 */
function onEnterKey(e: KeyboardEvent): void {
  if (e.isComposing || e.keyCode === 229) return
  e.preventDefault()
  send()
}

function send(): void {
  const question = draft.value.trim()
  // 会话加载中不发送：此刻 turns 尚未就位，新消息会插到历史前面且带错上下文
  if (!question || uploadingCount.value > 0 || loadingSession.value) return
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
    sessionId: sessionId.value,
    history,
    attachments: message.attachments.map((a) => ({ url: a.url, name: a.name })),
  }
  start(assistantAskUrl(subjectId.value), body, {
    onEvent(event, data) {
      if (event === 'session') {
        try {
          sessionId.value = (JSON.parse(data) as { id: number }).id
        } catch {
          // 会话 id 解析失败不影响本轮回答，下一问会重新建会话
        }
      } else if (event === 'sources') {
        try {
          turn.sources = JSON.parse(data) as SnippetVO[]
        } catch {
          turn.sources = []
        }
      } else if (event === 'delta') {
        turn.answer += data
        scrollToBottom()
      } else if (event === 'error') {
        // 已流出的部分答案保留，错误在其下方提示（模板按 answer 是否为空区分展示）
        turn.error = data || 'AI 服务暂不可用，请稍后重试'
      }
    },
    onError(errMsg) {
      turn.error = errMsg
    },
    onFinish() {
      turn.streaming = false
      scrollToBottom()
      refreshSessions()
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

// ---- 附件上传 ----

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

// ---- 其他 ----

function sourceTypeLabel(type: SnippetVO['sourceType']): string {
  if (type === 'BLOCK') return '知识板块'
  if (type === 'QUESTION') return '题库题目'
  return '文档片段'
}

/** 知识板块可跳转到所属资源详情 */
function openSource(s: SnippetVO): void {
  if (s.sourceType === 'BLOCK' && s.resourceId) {
    router.push(`/subjects/${subjectId.value}/resources/${s.resourceId}`)
  }
}

function scrollToBottom(smooth = true): void {
  nextTick(() => {
    threadRef.value?.scrollTo({
      top: threadRef.value.scrollHeight,
      behavior: smooth ? 'smooth' : 'auto',
    })
  })
}
</script>

<style scoped>
/* 视图整体固定在内容区可视高度内：对话在内部滚动，页面不随消息增多被拉长 */
.assistant-view {
  display: flex;
  flex-direction: column;
  max-width: 860px;
  margin: 0 auto;
  height: calc(100vh - 248px);
  min-height: 480px;
}

.assistant-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 14px;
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

/* ---- 头部动作：新对话 + 历史会话 ---- */

.head-actions {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.new-chat-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 14px;
  border: 1px solid var(--border-200);
  border-radius: 999px;
  background: var(--bg-surface, #fff);
  font-size: 13px;
  font-weight: 500;
  color: var(--text-700);
  cursor: pointer;
  transition: border-color 0.15s, color 0.15s, background-color 0.15s;
}

.new-chat-btn:hover {
  border-color: var(--primary-500);
  color: var(--primary-700);
  background: var(--primary-50);
}

.history-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border: 1px solid var(--border-200);
  border-radius: 50%;
  background: var(--bg-surface, #fff);
  color: var(--text-700);
  cursor: pointer;
  transition: border-color 0.15s, color 0.15s, background-color 0.15s;
}

.history-btn:hover,
.history-btn.is-open {
  border-color: var(--primary-500);
  color: var(--primary-700);
  background: var(--primary-50);
}

/* ---- 历史会话面板 ---- */

.session-panel {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  z-index: 20;
  width: 320px;
  max-height: 400px;
  display: flex;
  flex-direction: column;
  border: 1px solid var(--border-200);
  border-radius: 14px;
  background: var(--bg-surface, #fff);
  box-shadow: var(--shadow-lift, 0 8px 24px rgba(11, 36, 34, 0.12));
  overflow: hidden;
}

.panel-enter-active,
.panel-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.panel-enter-from,
.panel-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

.panel-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px 10px;
  border-bottom: 1px solid var(--border-200);
}

.panel-title {
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.08em;
  color: var(--text-500);
}

.panel-count {
  min-width: 18px;
  padding: 0 5px;
  border-radius: 9px;
  background: var(--primary-50, #eef6f4);
  font-size: 11px;
  line-height: 18px;
  text-align: center;
  color: var(--primary-700, #1f6f63);
}

.panel-empty {
  padding: 28px 16px;
  text-align: center;
  font-size: 13px;
  color: var(--text-500);
}

.session-list {
  overflow-y: auto;
  padding: 6px;
}

.session-item {
  display: flex;
  align-items: center;
  gap: 4px;
  border-radius: 8px;
  transition: background-color 0.15s;
}

.session-item:hover {
  background: var(--primary-50, #eef6f4);
}

.session-item.is-active {
  background: var(--primary-100, #dcebe8);
}

.session-main {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  height: 40px;
  padding: 0 10px;
  border: none;
  background: none;
  cursor: pointer;
  text-align: left;
}

.session-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  color: var(--text-900);
}

.session-item.is-active .session-title {
  font-weight: 700;
  color: var(--primary-700, #1f6f63);
}

.session-time {
  flex-shrink: 0;
  font-size: 11px;
  color: var(--text-500);
}

.session-ops {
  display: none;
  align-items: center;
  gap: 2px;
  padding-right: 6px;
}

.session-item:hover .session-ops {
  display: inline-flex;
}

.op-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border: none;
  border-radius: 6px;
  background: none;
  color: var(--text-500);
  cursor: pointer;
  transition: color 0.15s, background-color 0.15s;
}

.op-btn:hover {
  color: var(--primary-700);
  background: rgba(255, 255, 255, 0.7);
}

.op-btn.op-danger:hover {
  color: var(--danger-600, #c4453b);
}

.rename-input {
  flex: 1;
  height: 34px;
  margin: 3px 6px;
  padding: 0 10px;
  border: 1px solid var(--primary-500, #2a8074);
  border-radius: 8px;
  font-size: 13px;
  color: var(--text-900);
  outline: none;
  background: var(--bg-surface, #fff);
}

/* ---- 对话区 ---- */

.assistant-thread {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 20px 4px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.assistant-empty {
  padding: 40px 0;
}

.thread-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 24px 0;
  font-size: 13px;
  color: var(--text-500);
}

.turn {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.turn-time {
  align-self: flex-end;
  font-size: 11px;
  color: var(--text-500);
  opacity: 0.8;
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

/* 部分答案已流出时的中断提示：与正文留出间距 */
.turn-error-after {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--border-200);
}

/* ---- 输入区（Google AI Studio 风格：统一圆角容器） ---- */

.composer {
  margin-top: 16px;
  padding: 10px 12px 8px;
  border: 1px solid var(--border-200);
  border-radius: 16px;
  background: var(--bg-surface, #fff);
  transition: border-color 0.15s, box-shadow 0.15s;
}

.composer:focus-within {
  border-color: var(--primary-500, #2a8074);
  box-shadow: 0 0 0 3px rgba(42, 128, 116, 0.08);
}

/* 输入框随内容自动伸缩（autosize），外观融入容器 */
.composer-input :deep(.el-textarea__inner) {
  border: none;
  box-shadow: none !important;
  background: transparent;
  padding: 6px 4px;
  font-size: 14px;
  line-height: 1.6;
  color: var(--text-900);
}

.composer-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 4px;
}

.composer-attach {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border: none;
  border-radius: 50%;
  background: var(--primary-50, #eef6f4);
  color: var(--primary-700, #1f6f63);
  cursor: pointer;
  transition: background-color 0.15s, color 0.15s;
}

.composer-attach:hover {
  background: var(--primary-100, #dcebe8);
}

.composer-hint {
  flex: 1;
  text-align: right;
  font-size: 12px;
  color: var(--text-500);
  opacity: 0.75;
  user-select: none;
}

.composer-send {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 16px;
  border: none;
  border-radius: 999px;
  background: var(--accent-500, #c99a4b);
  color: #2a1d05;
  font-size: 13px;
  font-weight: 700;
  cursor: pointer;
  transition: background-color 0.15s, transform 0.15s, box-shadow 0.15s;
}

.composer-send:hover:not(:disabled) {
  background: #b9883a;
  transform: translateY(-1px);
  box-shadow: var(--shadow-lift, 0 4px 12px rgba(0, 0, 0, 0.12));
}

.composer-send:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

/* 待发送附件条（容器内展示） */
.attach-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 2px 2px 8px;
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

.attach-input {
  display: none;
}

@media (max-width: 768px) {
  .assistant-view {
    height: auto;
    min-height: calc(100vh - 260px);
  }

  .assistant-head {
    flex-direction: column;
  }

  .head-actions {
    align-self: flex-end;
  }

  .session-panel {
    width: min(320px, calc(100vw - 48px));
  }
}
</style>
