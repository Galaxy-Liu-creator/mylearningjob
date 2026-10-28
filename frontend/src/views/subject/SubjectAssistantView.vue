<template>
  <div class="assistant-view" data-testid="subject-assistant-page">
    <LearningPageHeader title="AI 助教" />
    <header class="assistant-head">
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
          :aria-expanded="panelOpen"
          aria-controls="assistant-session-list"
          @click="togglePanel"
        >
          <History :size="17" :stroke-width="1.75" aria-hidden="true" /><span>历史会话</span>
        </button>

        <!-- 历史会话面板 -->
        <Transition name="panel">
          <div v-if="panelOpen" id="assistant-session-list" class="session-panel" role="region" aria-label="历史会话列表">
            <p v-if="sessionsLoading" class="panel-empty" role="status">加载会话…</p>
            <div v-else-if="sessionsError" class="panel-error" role="alert">{{ sessionsError }}<button type="button" class="session-retry" @click="refreshSessions">重新加载</button></div>
            <div v-else-if="sessions.length === 0" class="panel-empty">暂无历史会话</div>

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
                    aria-label="会话名称"
                    :disabled="renaming"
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
    <div v-if="conversationError" class="assistant-error" role="alert">{{ conversationError }}<button v-if="failedSession" type="button" @click="openSession(failedSession)">重新加载会话</button></div>
    <div ref="threadRef" class="assistant-thread" tabindex="0" role="region" aria-label="对话内容">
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

            </button>
          </div>

          <div v-if="turn.error && !turn.answer" class="turn-error" role="alert">{{ turn.error }}</div>
          <div v-else-if="!turn.answer && turn.streaming" class="turn-pending">
            <span class="pending-dot" aria-hidden="true" /> 检索资料并思考中…
          </div>
          <template v-else>
            <MarkdownStream :text="turn.answer" />
            <!-- 中途出错：保留已流出的部分答案，错误提示附在下方 -->
            <div v-if="turn.error" class="turn-error turn-error-after" role="alert">回答中断：{{ turn.error }}</div>
          </template>
          <button v-if="turn.error && !turn.streaming" type="button" class="session-retry" @click="dispatch({ question: turn.question, attachments: [...turn.attachments] })">重试回答</button>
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
    <p v-if="attachmentError" class="assistant-error" role="alert">{{ attachmentError }}</p>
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
        :autosize="{ minRows: 2, maxRows: 5 }"
        aria-label="向 AI 助教提问"
        aria-description="Enter 发送，Shift+Enter 换行"
        maxlength="1000"
        resize="none"
        class="composer-input"
        :placeholder="streaming ? '继续提问，消息将排队发送' : '输入问题'"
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
import '@/styles/operations.css'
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
import LearningPageHeader from '@/components/LearningPageHeader.vue'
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
  '.c', '.h', '.cpp', '.hpp', '.cc', '.java', '.go', '.py', '.ts', '.tsx', '.vue',
  '.json', '.xml', '.yml', '.yaml', '.sql', '.sh', '.bat', '.kt', '.rs', '.rb', '.php', '.cs',
  '.png', '.jpg', '.jpeg', '.gif', '.webp',
].join(',')
const IMAGE_EXTENSIONS = new Set(['png', 'jpg', 'jpeg', 'gif', 'webp'])
const MAX_ATTACHMENTS = 5
const MAX_DOC_SIZE = 20 * 1024 * 1024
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
const sessionsLoading = ref(false)
const sessionsError = ref('')
const conversationError = ref('')
const attachmentError = ref('')
const failedSession = ref<QaSessionVO | null>(null)
const renaming = ref(false)
const editingId = ref<number | null>(null)
const editingTitle = ref('')
const headActionsRef = ref<HTMLElement | null>(null)
const renameInputRef = ref<HTMLInputElement[] | null>(null)

async function refreshSessions(): Promise<void> {
  const id = subjectId.value
  sessionsLoading.value = true; sessionsError.value = ''
  try { const data = await fetchAssistantSessions(id); if (id === subjectId.value) sessions.value = data }
  catch (cause) { if (id === subjectId.value) sessionsError.value = cause instanceof Error ? cause.message : '读取会话失败' }
  finally { if (id === subjectId.value) sessionsLoading.value = false }
}

/** 对话区代次：每次重置递增，用于丢弃在途会话加载的过期响应 */
let conversationSeq = 0

/** 清空对话区回到初始态（新对话/切换会话/切换学科共用），并使在途加载失效 */
function resetConversation(): void {
  conversationSeq++
  conversationError.value = ''
  failedSession.value = null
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
  } catch (cause) {
    if (seq === conversationSeq) { sessionId.value = null; failedSession.value = s; conversationError.value = cause instanceof Error ? cause.message : '读取会话失败' }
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
  if (editingId.value !== s.id || renaming.value) return
  const title = editingTitle.value.trim()
  if (!title) { sessionsError.value = '请输入会话名称'; return }
  if (title === s.title) { editingId.value = null; return }
  renaming.value = true
  try { await renameAssistantSession(subjectId.value, s.id, title); s.title = title; editingId.value = null }
  catch (cause) { sessionsError.value = cause instanceof Error ? cause.message : '重命名失败，请重试' }
  finally { renaming.value = false }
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
  } catch (cause) {
    sessionsError.value = cause instanceof Error ? cause.message : '删除失败，请重试'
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
  if (headActionsRef.value && !e.composedPath().includes(headActionsRef.value)) {
    panelOpen.value = false
    editingId.value = null
  }
}

function onDocKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && panelOpen.value) {
    panelOpen.value = false
    editingId.value = null
    headActionsRef.value?.querySelector<HTMLButtonElement>('.history-btn')?.focus()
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
    attachments: message.attachments.map((a) => ({ id: a.id, url: a.url, name: a.name })),
  }
  start(assistantAskUrl(subjectId.value), body, {
    onEvent(event, data) {
      if (event === 'session') {
        try {
          sessionId.value = (JSON.parse(data) as { id: number }).id
        } catch {
          turn.error = '会话信息读取失败，请重新开始对话'
        }
      } else if (event === 'sources') {
        try {
          turn.sources = JSON.parse(data) as SnippetVO[]
        } catch {
          turn.error = '引用来源读取失败，请重试回答'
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
  attachmentError.value = ''
  const seq = conversationSeq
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
      const attachment = await uploadAssistantAttachment(file)
      if (seq === conversationSeq) attachments.value.push(attachment)
    } catch (cause) {
      attachmentError.value = cause instanceof Error ? cause.message : '附件上传失败，请重新选择文件'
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
      behavior: smooth && !window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'smooth' : 'auto',
    })
  })
}
</script>

<style scoped>
.assistant-view { display:flex; flex-direction:column; max-width:1120px; margin:0 auto; height:calc(100svh - 261px); min-height:400px; }
.assistant-head { display:flex; justify-content:flex-end; padding-bottom:16px; border-bottom:1px solid var(--border-200); }
.head-actions { display:flex; align-items:center; gap:10px; position:relative; }
.new-chat-btn,.history-btn { display:inline-flex; align-items:center; justify-content:center; gap:8px; min-height:42px; padding:8px 14px; border:1px solid var(--border-200); border-radius:6px; background:var(--bg-surface); color:var(--text-700); font-size:14px; }
.new-chat-btn:hover,.history-btn:hover,.history-btn.is-open { color:var(--primary-700); background:var(--primary-50); }
.session-panel { position:absolute; top:calc(100% + 8px); right:0; z-index:15; width:min(400px,calc(100vw - 210px)); max-height: min(440px,60svh); overflow-y:auto; padding:8px; border:1px solid var(--border-200); border-radius:8px; background:var(--bg-surface); box-shadow:0 8px 24px rgba(11,36,34,.12); }
.panel-empty { margin:0; padding:24px; text-align:center; color:var(--text-500); font-size:14px; }
.session-item { display:flex; gap:4px; border-bottom:1px solid var(--border-200); }
.session-item.is-active { background:var(--primary-50); }
.session-main { flex:1; min-width:0; display:flex; flex-direction:column; align-items:flex-start; gap:6px; padding:12px 8px; background:transparent; text-align:left; }
.session-title { font-size:14px; color:var(--text-900); overflow-wrap:anywhere; }
.session-time { font-size:12px; color:var(--text-500); }
.session-ops { display:flex; align-items:center; }
.op-btn { display:inline-flex; align-items:center; justify-content:center; width:34px; min-height:40px; background:transparent; color:var(--text-700); }
.op-btn:hover { background:var(--primary-50); }
.rename-input { width:100%; margin:8px; min-height:40px; padding:8px; border:1px solid var(--primary-600); border-radius:4px; background:var(--bg-surface); color:var(--text-900); }
.assistant-thread { flex:1; min-height:160px; overflow-y:auto; padding:24px 4px; scrollbar-color:var(--border-200) var(--bg-surface); overscroll-behavior:contain; }
.turn + .turn { margin-top:28px; }
.turn-time { margin-bottom:12px; color:var(--text-500); font-size:12px; }
.bubble { font-size:15px; line-height:1.8; color:var(--text-700); overflow-wrap:anywhere; }
.bubble-user { width:fit-content; max-width:85%; margin-left:auto; padding:12px 16px; background:var(--primary-50); border-radius:8px; color:var(--text-900); }
.bubble-text { white-space:pre-wrap; }
.bubble-ai { margin-top:20px; max-width:78ch; }
.bubble-files { display:flex; flex-wrap:wrap; gap:8px; margin-top:10px; }
.bubble-file { display:inline-flex; align-items:center; gap:6px; font-size:12px; color:var(--text-700); }
.sources { display:flex; flex-wrap:wrap; gap:8px 16px; margin-bottom:16px; }
.source-card { display:inline-flex; align-items:center; gap:6px; max-width:100%; padding:6px 0; background:transparent; color:var(--primary-700); font-size:13px; text-align:left; text-decoration:underline; text-underline-offset:4px; }
.source-title { overflow-wrap:anywhere; min-width:0; }
.source-no { flex-shrink:0; }
.turn-error,.assistant-error,.panel-error { margin-block:12px; padding:12px; border:1px solid var(--danger-200); border-radius:6px; background:var(--danger-50); color:var(--text-900); font-size:14px; }
.session-retry,.assistant-error button { min-height:36px; padding:6px 10px; background:transparent; color:var(--primary-700); text-decoration:underline; text-underline-offset:3px; }
.turn-pending,.thread-loading { color:var(--text-500); font-size:14px; }
.queued-meta { display:flex; align-items:center; gap:16px; margin-top:8px; font-size:12px; }
.queued-tag { display:inline-flex; align-items:center; gap:6px; }
.queued-remove { min-height:32px; padding:4px 8px; background:transparent; color:var(--primary-700); }
.composer { flex-shrink:0; padding:12px; border:1px solid var(--border-200); border-radius:8px; background:var(--bg-surface); }
.composer:focus-within { outline:2px solid var(--primary-600); outline-offset:2px; }
.composer-input :deep(.el-textarea__inner) { background:transparent; border:0; box-shadow:none; color:var(--text-900); font:inherit; font-size:15px; line-height:1.8; padding:4px; }
.composer-input :deep(.el-textarea__inner::placeholder) { color:var(--text-500); }
.composer-bar { display:flex; justify-content:space-between; align-items:center; gap:12px; padding-top:8px; }
.composer-attach { display:inline-flex; align-items:center; justify-content:center; min-width:40px; min-height:40px; border:1px solid var(--border-200); border-radius:6px; background:var(--bg-surface); color:var(--primary-700); }
.composer-send { display:inline-flex; align-items:center; justify-content:center; gap:8px; min-height:40px; padding:8px 20px; border-radius:6px; background:var(--primary-600); color:#fff; font-size:14px; }
:global(html.dark .assistant-view .composer-send) { color:var(--ink-900); }
.composer-send:disabled { opacity:.55; cursor:not-allowed; }
.attach-input { display:none; }
.attach-list { display:flex; flex-wrap:wrap; gap:8px; margin-bottom:8px; }
.attach-chip { display:inline-flex; align-items:center; gap:6px; max-width:100%; padding:4px 8px; border:1px solid var(--border-200); border-radius:4px; font-size:12px; color:var(--text-700); }
.attach-name { overflow-wrap:anywhere; min-width:0; }
.attach-remove { display:inline-flex; align-items:center; justify-content:center; width:28px; min-height:28px; background:transparent; color:var(--text-700); }
@media (max-width:880px) { .assistant-view { height:calc(100svh - 305px); } }
</style>
