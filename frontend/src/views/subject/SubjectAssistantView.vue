<template>
  <div class="assistant-view" data-testid="subject-assistant-page">
    <h1 class="visually-hidden">{{ subjectName }} AI 助教</h1>

    <div class="assistant-split" :class="{ 'is-rail-collapsed': railCollapsed }">
      <!-- 左侧历史会话栏：透明背景与全局画布融合，零色差割裂 -->
      <aside class="session-rail" aria-label="历史会话栏" :aria-hidden="railCollapsed">
        <div class="session-rail-top">
          <div class="rail-search-box">
            <Search :size="13" aria-hidden="true" />
            <input
              v-model="sessionQuery"
              type="search"
              aria-label="搜索对话"
              placeholder="搜索对话"
              :disabled="railCollapsed"
            />
          </div>
          <button
            type="button"
            class="rail-icon-btn"
            title="创建新对话"
            aria-label="创建新对话"
            :disabled="railCollapsed"
            @click="newChat"
          >
            <SquarePen :size="15" aria-hidden="true" />
          </button>
          <button
            type="button"
            class="rail-icon-btn"
            title="收起会话栏"
            aria-label="收起会话栏"
            :disabled="railCollapsed"
            @click="railCollapsed = true"
          >
            <PanelLeftClose :size="15" aria-hidden="true" />
          </button>
        </div>

        <div class="session-scroll" role="region" aria-label="会话历史列表" @scroll="closeSessionMenu">
          <p v-if="sessionsLoading" class="rail-empty" role="status">加载会话…</p>
          <div v-else-if="sessionsError" class="rail-error" role="alert">
            <span>{{ sessionsError }}</span>
            <button type="button" class="rail-retry-btn" @click="refreshSessions">重新加载</button>
          </div>
          <p v-else-if="!sessions.length" class="rail-empty">暂无历史对话</p>
          <p v-else-if="!filteredSessions.length" class="rail-empty">没有匹配的对话</p>

          <div
            v-for="s in filteredSessions"
            :key="s.id"
            class="session-row"
            :class="{
              'is-active': s.id === sessionId,
              'is-menu-open': menuSession?.id === s.id,
            }"
          >
            <template v-if="editingId === s.id">
              <input
                ref="renameInputRef"
                v-model="editingTitle"
                class="session-rename-input"
                aria-label="重命名会话"
                maxlength="50"
                :disabled="renaming"
                @keydown.enter.prevent="confirmRename(s)"
                @keydown.esc.stop="editingId = null"
                @blur="confirmRename(s)"
              />
            </template>
            <template v-else>
              <button
                type="button"
                class="session-row-btn"
                :title="s.title"
                @click="openSession(s)"
              >
                {{ s.title }}
              </button>
              <button
                type="button"
                class="session-more-btn"
                :aria-expanded="menuSession?.id === s.id"
                aria-haspopup="menu"
                :aria-label="`更多操作：${s.title}`"
                title="更多操作"
                @click.stop="toggleSessionMenu(s, $event)"
              >
                <MoreHorizontal :size="15" aria-hidden="true" />
              </button>
            </template>
          </div>
        </div>
      </aside>

      <!-- 主对话台 -->
      <div class="chat-stage">
        <div class="chat-topbar">
          <div class="chat-topbar-left">
            <button
              v-if="railCollapsed"
              type="button"
              class="rail-expand-btn"
              title="展开会话栏"
              aria-label="展开会话栏"
              @click="railCollapsed = false"
            >
              <PanelLeftOpen :size="15" aria-hidden="true" />
            </button>
            <h2 class="chat-conv-title">{{ activeSessionTitle }}</h2>
          </div>

          <button
            type="button"
            class="top-config-trigger"
            :class="{ 'is-unconfigured': !aiConfigStore.isConfigured }"
            @click="drawerOpen = true"
          >
            <span class="status-dot" aria-hidden="true" />
            <template v-if="aiConfigStore.activeSelection">
              <span class="top-config-label">
                {{ aiConfigStore.activeSelection.provider.name }} · {{ aiConfigStore.activeSelection.model }}
              </span>
              <span class="top-config-count">
                {{ aiConfigStore.enabledProviders.length }} 家 / {{ aiConfigStore.totalModelsCount }} 模型
              </span>
            </template>
            <template v-else>
              <span class="top-config-label">
                {{ aiConfigStore.loading && !aiConfigStore.loaded ? '读取配置中…' : '未配置模型 · 请先配置 API' }}
              </span>
            </template>
            <SlidersHorizontal :size="14" aria-hidden="true" />
          </button>
        </div>

        <div v-if="conversationError" class="conversation-error" role="alert">
          <span>{{ conversationError }}</span>
          <button v-if="failedSession" type="button" class="inline-action-link" @click="openSession(failedSession)">
            重新加载会话
          </button>
        </div>

        <div ref="threadRef" class="chat-stream" tabindex="0" role="region" aria-label="对话内容">
          <div v-if="loadingSession" class="thread-loading" role="status">
            <span class="pending-dot" aria-hidden="true" />
            加载对话记录…
          </div>

          <!-- 新对话空状态 -->
          <div v-else-if="!turns.length && !conversationError" class="empty-welcome">
            <div class="empty-welcome-head">
              <span class="empty-mark" aria-hidden="true">
                <Sparkles :size="18" />
              </span>
              <div>
                <h3>{{ subjectName }} AI 助教</h3>
                <p>优先检索本学科讲义与题库作答；支持上传文档与题目截图，并在右下角切换模型与思考强度。</p>
              </div>
            </div>

            <div class="starter-grid">
              <button
                v-for="starter in STARTER_PROMPTS"
                :key="starter.title"
                type="button"
                class="starter-btn"
                @click="applyStarter(starter.prompt)"
              >
                <span class="starter-title">{{ starter.title }}</span>
                <span class="starter-sub">{{ starter.sub }}</span>
              </button>
            </div>
          </div>

          <!-- 对话流 -->
          <template v-else>
            <div v-for="(turn, i) in turns" :key="i" class="turn-block">
              <div class="user-msg">
                <div class="user-msg-text">{{ turn.question }}</div>
                <div v-if="turn.attachments.length" class="user-msg-files">
                  <span v-for="(a, ai) in turn.attachments" :key="ai" class="user-file-pill">
                    <component :is="a.kind === 'image' ? ImageIcon : FileText" :size="12" aria-hidden="true" />
                    {{ a.name }}
                  </span>
                </div>
              </div>

              <div class="ai-msg">
                <span class="ai-avatar" aria-hidden="true">
                  <Sparkles :size="14" />
                </span>

                <div class="ai-msg-body">
                  <!-- 引用出处芯片 + 展开摘录 -->
                  <div v-if="turn.sources.length" class="sources-block">
                    <div class="sources-strip">
                      <button
                        v-for="(s, idx) in turn.sources"
                        :key="`${i}-${idx}`"
                        type="button"
                        class="source-pill"
                        :class="{ 'is-selected': isSourceExpanded(i, idx) }"
                        :title="s.text"
                        @click="toggleSourceExcerpt(i, idx)"
                      >
                        <span class="source-index">[{{ idx + 1 }}]</span>
                        <span class="source-kind">{{ SOURCE_TYPE_LABEL[s.sourceType] ?? '资料' }}</span>
                        <span class="source-name">{{ s.title }}</span>
                      </button>
                    </div>

                    <div
                      v-if="expandedSource(i, turn.sources)"
                      class="source-excerpt-quote"
                    >
                      <div class="source-excerpt-head">
                        <span>{{ expandedSource(i, turn.sources)!.title }}</span>
                        <button
                          v-if="expandedSource(i, turn.sources)!.sourceType === 'BLOCK' && expandedSource(i, turn.sources)!.resourceId"
                          type="button"
                          class="source-excerpt-link"
                          @click="openSource(expandedSource(i, turn.sources)!)"
                        >
                          查看所属资料 →
                        </button>
                      </div>
                      <p>{{ expandedSource(i, turn.sources)!.text }}</p>
                    </div>
                  </div>

                  <div v-if="turn.error && !turn.answer" class="turn-error" role="alert">
                    <span>{{ turn.error }}</span>
                    <button
                      v-if="isConfigError(turn.error)"
                      type="button"
                      class="inline-action-link"
                      @click="drawerOpen = true"
                    >
                      前往配置 API
                    </button>
                  </div>

                  <div v-else-if="!turn.answer && turn.streaming" class="turn-pending" role="status">
                    <span class="pending-dot" aria-hidden="true" />
                    检索学科资料并生成中…
                  </div>

                  <template v-else>
                    <MarkdownStream :text="turn.answer" />
                    <div v-if="turn.error" class="turn-error" role="alert">
                      <span>中断：{{ turn.error }}</span>
                      <button
                        v-if="isConfigError(turn.error)"
                        type="button"
                        class="inline-action-link"
                        @click="drawerOpen = true"
                      >
                        前往配置 API
                      </button>
                    </div>
                  </template>

                  <div v-if="turn.answer || turn.time || turn.modelLabel" class="ai-msg-foot">
                    <button
                      v-if="turn.answer"
                      type="button"
                      class="foot-action-btn"
                      @click="copyAnswer(i, turn.answer)"
                    >
                      <Check v-if="copiedTurnIndex === i" :size="12" aria-hidden="true" />
                      <Copy v-else :size="12" aria-hidden="true" />
                      {{ copiedTurnIndex === i ? '已复制' : '复制回答' }}
                    </button>
                    <span v-if="turn.time" class="turn-time-note">{{ turn.time }}</span>
                    <span v-if="turn.modelLabel" class="turn-model-note">{{ turn.modelLabel }}</span>
                  </div>
                </div>
              </div>
            </div>
          </template>
        </div>

        <!-- 排队中的问题 -->
        <div v-if="queue.length" class="queued-bar" role="status">
          <div class="queued-chips">
            <span v-for="(q, qi) in queue" :key="qi" class="queued-chip">
              <Clock :size="12" aria-hidden="true" />
              <span class="queued-text">排队中：{{ q.question }}</span>
              <button
                type="button"
                class="queued-remove-btn"
                aria-label="取消排队问题"
                @click="removeQueued(qi)"
              >
                <X :size="12" aria-hidden="true" />
              </button>
            </span>
          </div>
        </div>

        <!-- 底部输入区：与正文流共用同一居中轨道 -->
        <div class="composer-anchor">
          <div class="composer-box">
            <div v-if="attachments.length" class="composer-chips">
              <span v-for="(a, ai) in attachments" :key="`${a.id}-${ai}`" class="composer-chip">
                <component :is="a.kind === 'image' ? ImageIcon : FileText" :size="12" aria-hidden="true" />
                <span class="composer-chip-name">{{ a.name }}</span>
                <button
                  type="button"
                  class="composer-chip-remove"
                  aria-label="移除附件"
                  @click="removeAttachment(ai)"
                >
                  <X :size="12" aria-hidden="true" />
                </button>
              </span>
            </div>

            <div v-if="attachmentError" class="attachment-error" role="alert">
              {{ attachmentError }}
            </div>

            <textarea
              v-model="draft"
              class="composer-textarea"
              rows="2"
              maxlength="1000"
              :placeholder="aiConfigStore.isConfigured
                ? '向 AI 助教提问（Enter 发送，Shift+Enter 换行）'
                : '请先点击右上角配置个人 API 密钥与模型后开始提问'"
              @keydown.enter.exact="onEnterKey"
            />

            <div class="composer-bar">
              <div class="composer-bar-left">
                <button
                  type="button"
                  class="composer-attach-btn"
                  :disabled="uploadingCount > 0"
                  title="上传文档 / 图片 / 代码"
                  @click="fileInputRef?.click()"
                >
                  <Plus :size="14" aria-hidden="true" />
                  {{ uploadingCount > 0 ? `上传中 (${uploadingCount})…` : '添加附件' }}
                </button>
                <input
                  ref="fileInputRef"
                  type="file"
                  class="attach-input"
                  multiple
                  :accept="ACCEPT_TYPES"
                  @change="onFilesChosen"
                />
              </div>

              <div class="composer-bar-right">
                <AiModelEffortPicker
                  :enabled-providers="aiConfigStore.enabledProviders"
                  :active-selection="aiConfigStore.activeSelection"
                  :effort="aiConfigStore.preference.reasoningEffort"
                  @select-effort="handleSelectEffort"
                  @select-model="handleSelectModel"
                  @open-config="drawerOpen = true"
                />

                <button
                  type="button"
                  class="composer-send-circle"
                  :disabled="!draft.trim() || uploadingCount > 0 || loadingSession || !aiConfigStore.isConfigured"
                  @click="send"
                >
                  <ArrowUp :size="14" :stroke-width="2.2" aria-hidden="true" />
                  {{ streaming ? '排队' : '发送提问' }}
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 会话「···」独立浮层菜单（挂载于 body，不被滚动条裁切；包一层 region 以满足无障碍地标） -->
    <Teleport to="body">
      <div v-if="menuSession" role="region" aria-label="会话快捷菜单">
        <div
          ref="menuRef"
          class="session-dropdown-menu"
          :style="menuStyle"
          role="menu"
          aria-label="会话操作"
          @click.stop
        >
          <button type="button" class="session-menu-item" role="menuitem" @click="triggerRenameFromMenu">
            <Pencil :size="13" aria-hidden="true" />
            重命名
          </button>
          <button type="button" class="session-menu-item is-danger" role="menuitem" @click="triggerDeleteFromMenu">
            <Trash2 :size="13" aria-hidden="true" />
            删除对话
          </button>
        </div>
      </div>
    </Teleport>

    <!-- 右侧滑出多供应商与 API 密钥配置抽屉 -->
    <AiProviderDrawer v-model:open="drawerOpen" />
  </div>
</template>

<script setup lang="ts">
import { computed, inject, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch, type Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowUp,
  Check,
  Clock,
  Copy,
  FileText,
  Image as ImageIcon,
  MoreHorizontal,
  PanelLeftClose,
  PanelLeftOpen,
  Pencil,
  Plus,
  Search,
  SlidersHorizontal,
  Sparkles,
  SquarePen,
  Trash2,
  X,
} from 'lucide-vue-next'
import AiModelEffortPicker from '@/components/assistant/AiModelEffortPicker.vue'
import AiProviderDrawer from '@/components/assistant/AiProviderDrawer.vue'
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
import type { SubjectVO } from '@/api/subject'
import { useAiConfigStore } from '@/stores/aiConfig'
import { effortLabelOf, type ReasoningEffort } from '@/utils/aiProvider'

interface Turn {
  question: string
  attachments: AssistantAttachment[]
  answer: string
  sources: SnippetVO[]
  streaming: boolean
  error: string
  time?: string
  modelLabel?: string | null
}

interface PendingMessage {
  question: string
  attachments: AssistantAttachment[]
}

const STARTER_PROMPTS = [
  {
    title: '梳理核心知识框架',
    sub: '按章节与高频考点归纳脉络',
    prompt: '请帮我梳理本学科的核心知识体系和常见高频考点。',
  },
  {
    title: '对比易混淆概念',
    sub: '用清晰对比表格辨析差异',
    prompt: '请列出本学科中最容易混淆的几组核心概念，并用对比表讲清区别。',
  },
  {
    title: '出题自测并分步讲解',
    sub: '附带解题思路与易错提醒',
    prompt: '请结合本学科重点给我出 2 道中等难度练习题，并给出分步讲解。',
  },
] as const

const SOURCE_TYPE_LABEL: Record<string, string> = {
  BLOCK: '讲义',
  CHUNK: '资料',
  QUESTION: '题库',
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
const subjectInfo = inject<Ref<SubjectVO | null> | null>('subjectInfo', null)
const subjectId = computed(() => Number(route.params.subjectId))
const subjectName = computed(() => subjectInfo?.value?.name || '当前学科')

const aiConfigStore = useAiConfigStore()
const drawerOpen = ref(false)

const { streaming, start, abort } = useSseStream()
const turns = reactive<Turn[]>([])
const queue = reactive<PendingMessage[]>([])
const draft = ref('')
const attachments = ref<AssistantAttachment[]>([])
const uploadingCount = ref(0)
const threadRef = ref<HTMLElement | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)

// ---- 左侧会话栏与「···」菜单 ----
const railCollapsed = ref(false)
const sessionQuery = ref('')
const sessionId = ref<number | null>(null)
const sessions = ref<QaSessionVO[]>([])
const loadingSession = ref(false)
const sessionsLoading = ref(false)
const sessionsError = ref('')
const conversationError = ref('')
const attachmentError = ref('')
const failedSession = ref<QaSessionVO | null>(null)
const renaming = ref(false)
const editingId = ref<number | null>(null)
const editingTitle = ref('')
const renameInputRef = ref<HTMLInputElement[] | null>(null)

const menuSession = ref<QaSessionVO | null>(null)
const menuRef = ref<HTMLElement | null>(null)
const menuStyle = reactive<Record<string, string>>({
  top: '0px',
  left: '0px',
})

// 回答扩展态
const expandedSourceByTurn = reactive<Record<number, number | null>>({})
const copiedTurnIndex = ref<number | null>(null)

const filteredSessions = computed(() => {
  const q = sessionQuery.value.trim().toLowerCase()
  if (!q) return sessions.value
  return sessions.value.filter((s) => s.title.toLowerCase().includes(q))
})

const activeSessionTitle = computed(() => {
  if (sessionId.value != null) {
    const found = sessions.value.find((s) => s.id === sessionId.value)
    if (found) return found.title
  }
  if (turns.length) {
    return turns[0].question.slice(0, 20)
  }
  return '新对话'
})

async function refreshSessions(): Promise<void> {
  const id = subjectId.value
  if (!Number.isFinite(id)) return
  sessionsLoading.value = true
  sessionsError.value = ''
  try {
    const data = await fetchAssistantSessions(id)
    if (id === subjectId.value) sessions.value = data
  } catch (cause) {
    if (id === subjectId.value) {
      sessionsError.value = cause instanceof Error ? cause.message : '读取会话失败'
    }
  } finally {
    if (id === subjectId.value) sessionsLoading.value = false
  }
}

let conversationSeq = 0

function resetConversation(): void {
  conversationSeq++
  conversationError.value = ''
  failedSession.value = null
  closeSessionMenu()
  Object.keys(expandedSourceByTurn).forEach((k) => delete expandedSourceByTurn[Number(k)])
  abort()
  queue.splice(0)
  turns.splice(0)
  sessionId.value = null
  loadingSession.value = false
}

async function openSession(s: QaSessionVO): Promise<void> {
  if (s.id === sessionId.value && !loadingSession.value) return
  closeSessionMenu()
  resetConversation()
  const seq = conversationSeq
  sessionId.value = s.id
  loadingSession.value = true
  try {
    const items = await fetchSessionMessages(subjectId.value, s.id)
    if (seq !== conversationSeq) return
    turns.push(...items.map(toTurn))
    scrollToBottom(false)
  } catch (cause) {
    if (seq === conversationSeq) {
      sessionId.value = null
      failedSession.value = s
      conversationError.value = cause instanceof Error ? cause.message : '读取会话失败'
    }
  } finally {
    if (seq === conversationSeq) loadingSession.value = false
  }
}

function newChat(): void {
  resetConversation()
  attachments.value = []
}

function toggleSessionMenu(session: QaSessionVO, event: MouseEvent): void {
  if (menuSession.value?.id === session.id) {
    closeSessionMenu()
    return
  }
  const btn = event.currentTarget as HTMLElement | null
  if (!btn) return
  const rect = btn.getBoundingClientRect()
  const menuW = 138
  const menuH = 82
  const openUp = rect.bottom + 4 + menuH > window.innerHeight - 10
  const top = openUp ? Math.max(8, rect.top - menuH - 4) : rect.bottom + 4
  const left = Math.min(Math.max(8, rect.right - menuW), window.innerWidth - menuW - 8)
  menuStyle.top = `${Math.round(top)}px`
  menuStyle.left = `${Math.round(left)}px`
  menuSession.value = session
}

function closeSessionMenu(): void {
  menuSession.value = null
}

function triggerRenameFromMenu(): void {
  const s = menuSession.value
  closeSessionMenu()
  if (s) startRename(s)
}

function triggerDeleteFromMenu(): void {
  const s = menuSession.value
  closeSessionMenu()
  if (s) void confirmDelete(s)
}

function startRename(s: QaSessionVO): void {
  editingId.value = s.id
  editingTitle.value = s.title
  void nextTick(() => renameInputRef.value?.[0]?.focus())
}

async function confirmRename(s: QaSessionVO): Promise<void> {
  if (editingId.value !== s.id || renaming.value) return
  const title = editingTitle.value.trim()
  if (!title) {
    sessionsError.value = '请输入会话名称'
    return
  }
  if (title === s.title) {
    editingId.value = null
    return
  }
  renaming.value = true
  try {
    await renameAssistantSession(subjectId.value, s.id, title)
    s.title = title
    editingId.value = null
  } catch (cause) {
    sessionsError.value = cause instanceof Error ? cause.message : '重命名失败，请重试'
  } finally {
    renaming.value = false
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
    modelLabel: item.modelLabel,
  }
}

function formatTime(iso: string): string {
  if (!iso || iso.length < 16) return ''
  return iso.slice(5, 16).replace('T', ' ')
}

function isConfigError(msg: string): boolean {
  return /配置|API\s*密钥|供应商/.test(msg)
}

// ---- 模型与思考强度选择 ----
async function handleSelectEffort(effort: ReasoningEffort): Promise<void> {
  try {
    const sel = aiConfigStore.activeSelection
    await aiConfigStore.selectPreference(
      sel?.provider.id ?? null,
      sel?.model ?? null,
      effort,
    )
  } catch {
    // 失败提示由 request 拦截器弹出
  }
}

async function handleSelectModel(providerId: number, model: string): Promise<void> {
  try {
    await aiConfigStore.selectPreference(
      providerId,
      model,
      aiConfigStore.preference.reasoningEffort,
    )
  } catch {
    // 失败提示由 request 拦截器弹出
  }
}

// ---- 引用摘录 & 复制 ----
function isSourceExpanded(turnIdx: number, sourceIdx: number): boolean {
  return expandedSourceByTurn[turnIdx] === sourceIdx
}

function toggleSourceExcerpt(turnIdx: number, sourceIdx: number): void {
  expandedSourceByTurn[turnIdx] = expandedSourceByTurn[turnIdx] === sourceIdx ? null : sourceIdx
}

function expandedSource(turnIdx: number, sources: SnippetVO[]): SnippetVO | null {
  const idx = expandedSourceByTurn[turnIdx]
  if (idx == null || idx < 0 || idx >= sources.length) return null
  return sources[idx]
}

async function copyAnswer(turnIdx: number, text: string): Promise<void> {
  try {
    await navigator.clipboard.writeText(text)
    copiedTurnIndex.value = turnIdx
    window.setTimeout(() => {
      if (copiedTurnIndex.value === turnIdx) copiedTurnIndex.value = null
    }, 1800)
  } catch {
    ElMessage.warning('浏览器限制了剪贴板访问，请手动选中复制')
  }
}

// ---- 提问 / 消息队列 ----
function applyStarter(prompt: string): void {
  draft.value = prompt
  if (aiConfigStore.isConfigured) {
    send()
  } else {
    drawerOpen.value = true
  }
}

function onEnterKey(e: KeyboardEvent): void {
  if (e.isComposing || e.keyCode === 229) return
  e.preventDefault()
  send()
}

function send(): void {
  if (!aiConfigStore.isConfigured) {
    drawerOpen.value = true
    return
  }
  const question = draft.value.trim()
  if (!question || uploadingCount.value > 0 || loadingSession.value) return
  const message: PendingMessage = { question, attachments: attachments.value.splice(0) }
  draft.value = ''

  if (streaming.value) {
    queue.push(message)
    scrollToBottom()
    return
  }
  dispatch(message)
}

function dispatch(message: PendingMessage): void {
  const history: AskHistoryItem[] = turns
    .filter((t) => t.answer && !t.error)
    .slice(-3)
    .map((t) => ({ q: t.question, a: t.answer }))

  const sel = aiConfigStore.activeSelection
  const effort = aiConfigStore.preference.reasoningEffort
  const snapshotLabel = sel ? `${sel.model} · ${effortLabelOf(effort)}` : null

  const turn = reactive<Turn>({
    question: message.question,
    attachments: message.attachments,
    answer: '',
    sources: [],
    streaming: true,
    error: '',
    modelLabel: snapshotLabel,
  })
  turns.push(turn)
  scrollToBottom()

  const body = {
    question: message.question,
    sessionId: sessionId.value,
    history,
    attachments: message.attachments.map((a) => ({ id: a.id, url: a.url, name: a.name })),
    providerId: sel?.provider.id ?? null,
    model: sel?.model ?? null,
    reasoningEffort: effort,
  }
  start(assistantAskUrl(subjectId.value), body, {
    onEvent(event, data) {
      if (event === 'session') {
        try {
          const parsed = JSON.parse(data) as { id: number; modelLabel?: string }
          sessionId.value = parsed.id
          if (parsed.modelLabel) turn.modelLabel = parsed.modelLabel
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
        turn.error = data || 'AI 服务暂不可用，请稍后重试'
      }
    },
    onError(errMsg) {
      turn.error = errMsg
    },
    onFinish() {
      turn.streaming = false
      scrollToBottom()
      void refreshSessions()
      flushQueue()
    },
  })
}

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

function openSource(s: SnippetVO): void {
  if (s.sourceType === 'BLOCK' && s.resourceId) {
    void router.push(`/subjects/${subjectId.value}/resources/${s.resourceId}`)
  }
}

function scrollToBottom(smooth = true): void {
  void nextTick(() => {
    threadRef.value?.scrollTo({
      top: threadRef.value.scrollHeight,
      behavior: smooth && !window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'smooth' : 'auto',
    })
  })
}

function onDocumentClick(): void {
  if (menuSession.value) closeSessionMenu()
}

function onDocumentKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && menuSession.value) closeSessionMenu()
}

onMounted(() => {
  document.addEventListener('click', onDocumentClick)
  document.addEventListener('keydown', onDocumentKeydown)
  void refreshSessions()
  void aiConfigStore.ensureLoaded()
  if (route.query.config === '1') {
    drawerOpen.value = true
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocumentClick)
  document.removeEventListener('keydown', onDocumentKeydown)
})

watch(
  () => route.query.config,
  (val) => {
    if (val === '1') drawerOpen.value = true
  },
)

watch(subjectId, (id) => {
  if (!Number.isFinite(id)) return
  resetConversation()
  attachments.value = []
  draft.value = ''
  sessions.value = []
  void refreshSessions()
})
</script>

<style scoped>
.assistant-view {
  --muted-fg: #546c67;
  --assistant-primary-fg: #ffffff;
  --warn-surface: #fdf6e9;
  --warn-border: #ecd6ae;
  --warn-text: #8a5b14;
  display: flex;
  flex-direction: column;
  width: 100%;
  height: calc(100svh - 268px);
  min-height: 400px;
}

:global(html.dark .assistant-view) {
  --muted-fg: #9ab1aa;
  --assistant-primary-fg: var(--ink-900);
  --warn-surface: #302614;
  --warn-border: #594522;
  --warn-text: #f0c478;
}

.assistant-split {
  flex: 1;
  min-height: 0;
  height: 100%;
  display: grid;
  grid-template-columns: 224px minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
  transition: grid-template-columns 200ms cubic-bezier(.22, 1, .36, 1);
}

.assistant-split.is-rail-collapsed {
  grid-template-columns: 0px minmax(0, 1fr);
}

/* 左侧历史会话栏：透明背景无色差割裂 */
.session-rail {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
  border-right: 1px solid var(--border-200);
  background: transparent;
}

.session-rail-top {
  display: flex;
  align-items: center;
  gap: 5px;
  padding: 6px 10px 8px 0;
}

.rail-search-box {
  flex: 1;
  min-width: 0;
  height: 32px;
  padding: 0 8px;
  border-radius: 8px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--muted-fg);
  transition: border-color 140ms ease, box-shadow 140ms ease;
}

.rail-search-box:focus-within {
  border-color: var(--primary-600);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--primary-600) 14%, transparent);
}

.rail-search-box input {
  width: 100%;
  min-width: 0;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text-900);
  font-size: 12.5px;
}

.rail-search-box input::placeholder {
  color: var(--muted-fg);
}

.rail-icon-btn,
.rail-expand-btn {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  color: var(--text-700);
  transition: background-color 140ms ease, color 140ms ease;
}

.rail-icon-btn:hover,
.rail-expand-btn:hover {
  background: var(--primary-50);
  color: var(--primary-700);
}

.session-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 4px 10px 10px 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.rail-empty {
  padding: 18px 8px;
  text-align: center;
  font-size: 12.5px;
  color: var(--muted-fg);
}

.rail-error {
  padding: 10px;
  border-radius: 8px;
  background: var(--danger-50);
  border: 1px solid var(--danger-200);
  font-size: 12px;
  color: var(--danger-600);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.rail-retry-btn {
  align-self: flex-start;
  font-size: 12px;
  font-weight: 600;
  color: var(--primary-700);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.session-row {
  display: flex;
  align-items: center;
  gap: 4px;
  min-height: 38px;
  padding: 2px 6px 2px 10px;
  border-radius: 8px;
  color: var(--text-700);
  transition: background-color 130ms ease, color 130ms ease;
}

.session-row:hover {
  background: color-mix(in srgb, var(--primary-50) 68%, transparent);
}

.session-row.is-active {
  background: var(--primary-50);
  color: var(--primary-700);
  font-weight: 600;
}

.session-row.is-menu-open {
  background: var(--primary-50);
}

.session-row-btn {
  flex: 1;
  min-width: 0;
  text-align: left;
  font-size: 13px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  padding: 4px 0;
}

.session-more-btn {
  width: 26px;
  height: 26px;
  border-radius: 6px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  color: var(--muted-fg);
  opacity: 0;
  transition: opacity 130ms ease, background-color 130ms ease, color 130ms ease;
}

.session-row:hover .session-more-btn,
.session-row:focus-within .session-more-btn,
.session-row.is-active .session-more-btn,
.session-row.is-menu-open .session-more-btn {
  opacity: 1;
}

.session-more-btn:hover,
.session-row.is-menu-open .session-more-btn {
  background: var(--bg-surface);
  color: var(--text-900);
}

.session-rename-input {
  flex: 1;
  min-width: 0;
  height: 28px;
  padding: 0 7px;
  border-radius: 6px;
  border: 1px solid var(--primary-600);
  background: var(--bg-surface);
  color: var(--text-900);
  font-size: 12.5px;
  outline: none;
}

/* 主对话区域 */
.chat-stage {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  padding: 0 4px 0 22px;
}

.chat-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 44px;
  padding: 2px 0 10px;
  border-bottom: 1px solid var(--border-200);
  flex-shrink: 0;
}

.chat-topbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.chat-conv-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-900);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.top-config-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 32px;
  max-width: 440px;
  padding: 4px 12px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  color: var(--text-700);
  font-size: 12.5px;
  font-weight: 500;
  transition: border-color 140ms ease, background-color 140ms ease, color 140ms ease;
}

.top-config-trigger:hover {
  border-color: var(--primary-500);
  background: var(--primary-50);
  color: var(--primary-700);
}

.top-config-trigger.is-unconfigured {
  border-color: var(--warn-border);
  background: var(--warn-surface);
  color: var(--warn-text);
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
  background: var(--success-600);
}

.top-config-trigger.is-unconfigured .status-dot {
  background: var(--warn-text);
}

.top-config-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
}

.top-config-count {
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--surface-sunken);
  color: var(--muted-fg);
  font-size: 11px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  flex-shrink: 0;
}

.conversation-error {
  margin-top: 10px;
  padding: 10px 14px;
  border-radius: 9px;
  background: var(--danger-50);
  border: 1px solid var(--danger-200);
  color: var(--danger-600);
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.inline-action-link {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--primary-700);
  text-decoration: underline;
  text-underline-offset: 3px;
  flex-shrink: 0;
}

/* 正文流与输入框共用同一居中轨道（与设计稿第 8 版严格对齐） */
.chat-stream,
.composer-anchor {
  width: 100%;
  max-width: 1040px;
  margin-inline: auto;
}

.chat-stream {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 18px 4px;
  display: flex;
  flex-direction: column;
  gap: 22px;
  overscroll-behavior: contain;
}

.empty-welcome {
  margin: auto;
  max-width: 680px;
  width: 100%;
  padding: 16px 4px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 16px;
}

.empty-welcome-head {
  display: flex;
  align-items: center;
  gap: 12px;
}

.empty-mark {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  background: var(--primary-50);
  color: var(--primary-700);
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.empty-welcome-head h3 {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  color: var(--text-900);
  line-height: 1.35;
}

.empty-welcome-head p {
  font-size: 13px;
  color: var(--muted-fg);
  margin-top: 2px;
}

.starter-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
  width: 100%;
}

.starter-btn {
  padding: 13px 14px;
  border-radius: 10px;
  text-align: left;
  border: 1px solid var(--workspace-card-border, var(--border-200));
  background: var(--workspace-card-fill, var(--bg-surface));
  box-shadow: var(--workspace-card-shadow, none);
  display: flex;
  flex-direction: column;
  gap: 5px;
  transition: border-color 140ms ease, background-color 140ms ease, transform 140ms ease;
}

.starter-btn:hover {
  border-color: var(--primary-500);
  background: var(--primary-50);
  transform: translateY(-1px);
}

.starter-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-900);
  line-height: 1.4;
}

.starter-sub {
  font-size: 11.5px;
  color: var(--muted-fg);
  line-height: 1.45;
}

.turn-block {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.user-msg {
  align-self: flex-end;
  max-width: 72%;
  padding: 11px 15px;
  border-radius: 12px 12px 4px 12px;
  background: var(--primary-50);
  color: var(--text-900);
  font-size: 14px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}

.user-msg-text {
  white-space: pre-wrap;
}

.user-msg-files {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 7px;
}

.user-file-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 2px 8px;
  border-radius: 6px;
  background: color-mix(in srgb, var(--primary-600) 10%, transparent);
  font-size: 11.5px;
  color: var(--primary-700);
  font-weight: 500;
}

.ai-msg {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  width: 100%;
  max-width: 100%;
}

.ai-avatar {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  flex-shrink: 0;
  margin-top: 2px;
  background: var(--primary-600);
  color: var(--assistant-primary-fg);
  display: grid;
  place-items: center;
}

.ai-msg-body {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sources-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sources-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.source-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 4px 9px;
  border-radius: 8px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  font-size: 12px;
  color: var(--text-700);
  transition: border-color 140ms ease, background-color 140ms ease, color 140ms ease;
}

.source-pill:hover,
.source-pill.is-selected {
  border-color: var(--primary-500);
  background: var(--primary-50);
  color: var(--primary-700);
}

.source-index {
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 700;
  color: var(--primary-700);
}

.source-kind {
  padding: 1px 5px;
  border-radius: 4px;
  font-size: 10.5px;
  font-weight: 600;
  background: var(--surface-sunken);
  color: var(--muted-fg);
}

.source-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 280px;
}

.source-excerpt-quote {
  padding: 9px 12px;
  border: 1px solid var(--border-200);
  background: var(--surface-sunken);
  border-radius: 9px;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--text-700);
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.source-excerpt-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-900);
}

.source-excerpt-link {
  font-size: 12px;
  font-weight: 600;
  color: var(--primary-700);
}

.source-excerpt-link:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
}

.turn-error {
  padding: 9px 12px;
  border-radius: 8px;
  background: var(--danger-50);
  border: 1px solid var(--danger-200);
  color: var(--danger-600);
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 12px;
}

.turn-pending,
.thread-loading {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  color: var(--muted-fg);
}

.pending-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--primary-500);
  animation: dot-pulse 1s ease-in-out infinite;
}

@keyframes dot-pulse {
  50% {
    opacity: 0.25;
    transform: scale(0.75);
  }
}

.ai-msg-foot {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.foot-action-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 8px;
  border-radius: 6px;
  font-size: 12px;
  color: var(--muted-fg);
}

.foot-action-btn:hover {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.turn-time-note {
  font-size: 11.5px;
  color: var(--muted-fg);
}

.turn-model-note {
  margin-left: auto;
  font-family: var(--font-mono);
  font-size: 11px;
  color: var(--muted-fg);
}

/* 排队栏 */
.queued-bar {
  width: 100%;
  max-width: 1040px;
  margin-inline: auto;
  padding: 0 4px 8px;
}

.queued-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.queued-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 3px 9px;
  border-radius: 999px;
  background: var(--surface-sunken);
  border: 1px solid var(--border-200);
  font-size: 12px;
  color: var(--text-700);
}

.queued-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 280px;
}

.queued-remove-btn {
  display: inline-grid;
  place-items: center;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  color: var(--muted-fg);
}

.queued-remove-btn:hover {
  background: var(--border-200);
  color: var(--text-900);
}

/* 底部输入框 */
.composer-anchor {
  position: relative;
  flex-shrink: 0;
}

.composer-box {
  padding: 10px 14px 9px;
  border: 1px solid var(--workspace-card-border, var(--border-200));
  border-radius: 14px;
  background: var(--workspace-card-fill, var(--bg-surface));
  box-shadow: var(--workspace-card-shadow, none);
  transition: border-color 140ms ease, box-shadow 140ms ease;
}

.composer-box:focus-within {
  border-color: var(--primary-500);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--primary-600) 12%, transparent);
}

.composer-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 6px;
}

.composer-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 100%;
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--surface-sunken);
  border: 1px solid var(--border-200);
  font-size: 11.5px;
  color: var(--text-700);
}

.composer-chip-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 220px;
}

.composer-chip-remove {
  display: inline-grid;
  place-items: center;
  width: 16px;
  height: 16px;
  border-radius: 4px;
  color: var(--muted-fg);
}

.composer-chip-remove:hover {
  background: var(--border-200);
  color: var(--text-900);
}

.attachment-error {
  margin-bottom: 6px;
  padding: 5px 10px;
  border-radius: 7px;
  background: var(--danger-50);
  border: 1px solid var(--danger-200);
  font-size: 12px;
  color: var(--danger-600);
}

.composer-textarea {
  width: 100%;
  min-height: 44px;
  max-height: 140px;
  resize: none;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text-900);
  font-size: 14px;
  line-height: 1.55;
}

.composer-textarea::placeholder {
  color: var(--muted-fg);
}

.composer-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 12px;
  padding-top: 8px;
  margin-top: 4px;
  border-top: 1px solid var(--border-100);
}

.composer-bar-left {
  display: flex;
  align-items: center;
  gap: 6px;
}

.composer-attach-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-height: 30px;
  padding: 0 9px;
  border-radius: 7px;
  font-size: 12px;
  color: var(--muted-fg);
  transition: background-color 140ms ease, color 140ms ease;
}

.composer-attach-btn:hover:not(:disabled) {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.attach-input {
  display: none;
}

.composer-bar-right {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.composer-send-circle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-height: 32px;
  padding: 0 14px;
  border-radius: 999px;
  background: var(--primary-600);
  color: var(--assistant-primary-fg);
  font-size: 12.5px;
  font-weight: 600;
  transition: background-color 140ms ease, opacity 140ms ease;
}

.composer-send-circle:hover:not(:disabled) {
  background: var(--primary-700);
}

.composer-send-circle:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

@media (max-width: 1180px) {
  .assistant-split {
    grid-template-columns: 188px minmax(0, 1fr);
  }
  .chat-stage {
    padding-left: 16px;
  }
  .starter-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 880px) {
  .assistant-view {
    height: auto;
    min-height: 440px;
  }
  .assistant-split {
    grid-template-columns: minmax(0, 1fr);
  }
  .session-rail {
    border-right: 0;
    border-bottom: 1px solid var(--border-200);
    max-height: 170px;
  }
  .chat-stage {
    padding: 12px 0 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .assistant-split,
  .starter-btn,
  .pending-dot {
    animation: none;
    transition: none;
  }
}
</style>

<style scoped>
/* 挂载在 body 的会话「···」浮层菜单 */
.session-dropdown-menu {
  --menu-surface: var(--workspace-card-fill, var(--bg-surface));
  --menu-border: var(--workspace-card-border, var(--border-200));
  --menu-shadow: 0 12px 34px -8px rgba(11, 36, 34, 0.2), 0 2px 10px -2px rgba(11, 36, 34, 0.08);
  position: fixed;
  z-index: 95;
  min-width: 138px;
  padding: 5px;
  border-radius: 10px;
  background: var(--menu-surface);
  border: 1px solid var(--menu-border);
  box-shadow: var(--menu-shadow);
  display: flex;
  flex-direction: column;
  gap: 2px;
}

:global(html.dark .session-dropdown-menu) {
  --menu-surface: #172f28;
  --menu-border: #2d4b41;
  --menu-shadow: 0 20px 50px -10px rgba(0, 0, 0, 0.68);
}

.session-menu-item {
  width: 100%;
  min-height: 32px;
  padding: 5px 10px;
  border-radius: 7px;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--text-700);
  text-align: left;
  transition: background-color 120ms ease, color 120ms ease;
}

.session-menu-item:hover {
  background: var(--surface-sunken);
  color: var(--primary-700);
}

.session-menu-item.is-danger {
  color: var(--danger-600);
}

.session-menu-item.is-danger:hover {
  background: var(--danger-50);
  color: var(--danger-600);
}
</style>
