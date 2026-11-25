<template>
  <div class="assistant-view" data-testid="subject-assistant-page">
    <h1 class="visually-hidden">{{ subjectName }} AI 助教</h1>

    <div class="assistant-stage" :class="{ 'is-sessions-open': historyOpen }">
      <!-- 左侧常驻可收展历史会话栏（紧邻 56px 课程 Icon Rail） -->
      <aside
        id="assistant-history-drawer"
        class="session-rail"
        aria-label="历史会话栏"
        :aria-hidden="!historyOpen"
      >
        <div class="session-rail-head">
          <strong class="session-rail-title">AI 助教</strong>
          <div class="session-rail-actions">
            <button
              type="button"
              class="rail-icon-btn"
              title="搜索对话"
              aria-label="搜索对话"
              :aria-expanded="searchOpen"
              @click="toggleSessionSearch"
            >
              <Search :size="16" :stroke-width="1.8" aria-hidden="true" />
            </button>
            <button
              type="button"
              class="rail-icon-btn history-toggle-btn"
              title="收起对话栏"
              aria-label="收起对话栏"
              :aria-expanded="historyOpen"
              aria-controls="assistant-history-drawer"
              @click="toggleHistoryDrawer"
            >
              <PanelLeft :size="16" :stroke-width="1.8" aria-hidden="true" />
            </button>
          </div>
        </div>

        <button
          type="button"
          class="rail-new-chat-btn"
          title="创建新对话"
          aria-label="创建新对话"
          @click="newChat"
        >
          <SquarePen :size="16" :stroke-width="1.8" aria-hidden="true" />
          <span>新对话</span>
        </button>

        <div v-show="searchOpen" class="session-rail-search">
          <div class="rail-search-box">
            <Search :size="14" aria-hidden="true" />
            <input
              ref="searchInputRef"
              v-model="sessionQuery"
              type="search"
              aria-label="搜索对话"
              placeholder="搜索本课程对话"
            />
          </div>
        </div>

        <div class="session-scroll" role="region" aria-label="会话历史列表" @scroll="closeSessionMenu">
          <p v-if="sessionsLoading" class="rail-empty" role="status">加载会话…</p>
          <div v-else-if="sessionsError" class="rail-error" role="alert">
            <span>{{ sessionsError }}</span>
            <button type="button" class="rail-retry-btn" @click="refreshSessions">重新加载</button>
          </div>
          <p v-else-if="!sessions.length" class="rail-empty">暂无历史对话</p>
          <p v-else-if="!filteredSessions.length" class="rail-empty">没有匹配的对话</p>

          <template v-else>
            <div class="session-group-label">最近</div>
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
          </template>
        </div>
      </aside>

      <!-- 右侧满屏纯净对话画布 -->
      <div class="chat-canvas">
        <div class="chat-topbar">
          <div class="chat-topbar-left">
            <button
              v-if="!historyOpen"
              type="button"
              class="rail-icon-btn history-toggle-btn"
              title="展开对话栏"
              aria-label="展开对话栏"
              :aria-expanded="historyOpen"
              aria-controls="assistant-history-drawer"
              @click="toggleHistoryDrawer"
            >
              <PanelLeft :size="17" :stroke-width="1.8" aria-hidden="true" />
            </button>
            <button
              v-if="!historyOpen"
              type="button"
              class="rail-icon-btn top-new-btn"
              title="新对话"
              aria-label="新对话"
              @click="newChat"
            >
              <SquarePen :size="16" :stroke-width="1.8" aria-hidden="true" />
            </button>
            <h2 v-if="!isEmptyWelcome" class="chat-conv-title">{{ activeSessionTitle }}</h2>
          </div>

          <div class="chat-topbar-right">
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
              </template>
              <template v-else>
                <span class="top-config-label">
                  {{ aiConfigStore.loading && !aiConfigStore.loaded ? '读取配置中…' : '未配置模型 · 请先配置 API' }}
                </span>
              </template>
              <SlidersHorizontal :size="13" aria-hidden="true" />
            </button>
          </div>
        </div>

        <!-- 主对话区：空态居中单行胶囊，对话态一右一左上下交替 -->
        <div class="chat-body" :class="{ 'is-empty': isEmptyWelcome }">
          <div v-if="conversationError" class="conversation-error" role="alert">
            <span>{{ conversationError }}</span>
            <button v-if="failedSession" type="button" class="inline-action-link" @click="openSession(failedSession)">
              重新加载会话
            </button>
          </div>

          <!-- 空状态居中标题 -->
          <div v-if="isEmptyWelcome" class="empty-welcome-head">
            <h2 class="empty-welcome-title">随时可以开始。</h2>
          </div>

          <!-- 一右一左上下交叉多轮对话流 -->
          <div
            v-else
            ref="threadRef"
            class="chat-stream"
            tabindex="0"
            role="region"
            aria-label="对话内容"
          >
            <div v-if="loadingSession" class="thread-loading" role="status">
              <span class="pending-dot" aria-hidden="true" />
              加载对话记录…
            </div>

            <div v-else class="thread-track">
              <div v-for="(turn, i) in turns" :key="i" class="turn-block">
                <div class="user-row">
                  <div class="user-msg">
                    <div class="user-msg-text">{{ turn.question }}</div>
                  </div>
                  <div v-if="turn.references.length || turn.attachments.length" class="user-msg-files">
                    <span
                      v-for="r in turn.references"
                      :key="`${r.type}-${r.id}`"
                      class="user-file-pill is-ref"
                      :title="`${r.type === 'RESOURCE' ? '引用讲义' : '引用题库'}：${r.title}`"
                    >
                      <component :is="r.type === 'RESOURCE' ? BookOpen : ListChecks" :size="12" aria-hidden="true" />
                      <span class="user-pill-label">{{ r.title }}</span>
                    </span>
                    <span v-for="(a, ai) in turn.attachments" :key="ai" class="user-file-pill">
                      <component :is="a.kind === 'image' ? ImageIcon : FileText" :size="12" aria-hidden="true" />
                      <span class="user-pill-label">{{ a.name }}</span>
                    </span>
                  </div>
                </div>

                <div class="ai-msg">
                  <div class="ai-msg-body">
                    <!-- 分阶段思考进度（思考期间展开展示各小阶段完成情况与实时耗时，完成后自动收拢可随时展开） -->
                    <div
                      v-if="hasThinkingTrace(turn)"
                      class="thinking-block"
                      :class="{
                        'is-active': turn.streaming && !turn.answer && !turn.error,
                        'is-open': turn.thinkingExpanded,
                      }"
                    >
                      <button
                        type="button"
                        class="thinking-header"
                        :aria-expanded="turn.thinkingExpanded"
                        @click="toggleTurnThinking(turn)"
                      >
                        <span class="thinking-title">{{ thinkingHeaderLabel(turn) }}</span>
                        <span class="thinking-timer">{{ formatThinkingSeconds(turnElapsedSec(turn)) }}</span>
                        <ChevronDown :size="14" :stroke-width="1.9" class="thinking-chevron" aria-hidden="true" />
                      </button>

                      <div v-show="turn.thinkingExpanded" class="thinking-steps" role="list" aria-label="AI 思考阶段进度">
                        <div
                          v-for="step in turn.steps"
                          :key="step.id"
                          class="thinking-step"
                          :class="{ 'is-running': step.status === 'running' }"
                          role="listitem"
                        >
                          <button
                            v-if="stepHasExpandableDetail(turn, step)"
                            type="button"
                            class="thinking-step-row is-clickable"
                            :aria-expanded="isStepExpanded(turn, step)"
                            @click="toggleStepDetail(turn, step)"
                          >
                            <span class="thinking-step-text">{{ formatStepLabel(turn, step) }}</span>
                            <ChevronRight
                              :size="13"
                              :stroke-width="1.9"
                              class="thinking-step-chevron"
                              :class="{ 'is-open': isStepExpanded(turn, step) }"
                              aria-hidden="true"
                            />
                          </button>
                          <div v-else class="thinking-step-row">
                            <span class="thinking-step-text">{{ formatStepLabel(turn, step) }}</span>
                          </div>

                          <div
                            v-if="step.id === 'thinking' && turn.reasoning && turn.reasoningExpanded"
                            class="thinking-detail is-reasoning"
                          >
                            {{ turn.reasoning }}
                          </div>
                          <div
                            v-else-if="step.id !== 'thinking' && step.detail && step.expanded"
                            class="thinking-detail"
                          >
                            {{ step.detail }}
                          </div>
                        </div>

                        <div
                          v-if="!turn.steps.length && turn.streaming && !turn.answer"
                          class="thinking-step is-running"
                          role="listitem"
                        >
                          <div class="thinking-step-row">
                            <span class="thinking-step-text">正在连接并准备检索学科资料…</span>
                          </div>
                        </div>
                      </div>
                    </div>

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

                    <div v-else-if="!turn.answer && turn.streaming && !hasThinkingTrace(turn)" class="turn-pending" role="status">
                      <span class="pending-dot" aria-hidden="true" />
                      检索学科资料并生成中…
                    </div>

                    <template v-else-if="turn.answer || !turn.streaming">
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
            </div>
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

          <!-- 自适应输入栏：单行紧凑胶囊，多行或长文本时输入区独占上排全宽、工具栏自然下移 -->
          <div class="composer-anchor">
            <div
              ref="composerBoxRef"
              class="composer-box"
              :class="{
                'is-expanded': composerExpanded,
                'has-chips': selectedRefs.length > 0 || attachments.length > 0,
              }"
            >
              <!-- 「@」引用讲义与题库下拉菜单 -->
              <div
                v-if="mentionOpen"
                ref="mentionPopoverRef"
                id="assistant-mention-listbox"
                class="mention-popover"
                :class="mentionPlacement === 'down' ? 'is-down' : 'is-up'"
                :style="{ maxHeight: `${mentionMaxHeight}px` }"
                role="listbox"
                aria-label="引用本学科讲义或题库"
                @mousedown.prevent
              >
                <div v-if="refsLoading" class="mention-state" role="status">
                  正在加载本学科讲义与题库…
                </div>
                <div v-else-if="refsError" class="mention-state is-error" role="alert">
                  <span>{{ refsError }}</span>
                  <button type="button" class="mention-retry-btn" @click="loadReferenceOptions">重试</button>
                </div>
                <div v-else-if="!hasAnyReferenceOption" class="mention-state">
                  当前学科暂无可引用的讲义或题库
                </div>
                <div v-else-if="!flatMentionItems.length" class="mention-state">
                  未找到包含「{{ mentionQuery }}」的讲义或题库
                </div>
                <div v-else class="mention-scroll">
                  <div v-if="filteredResources.length" class="mention-group" role="group" aria-label="讲义">
                    <div class="mention-group-label">讲义</div>
                    <button
                      v-for="(item, idx) in filteredResources"
                      :id="mentionOptionId(item)"
                      :key="`RES-${item.id}`"
                      type="button"
                      class="mention-item"
                      :class="{
                        'is-highlighted': mentionActiveIndex === idx,
                        'is-selected': isRefSelected(item),
                      }"
                      role="option"
                      :aria-selected="isRefSelected(item)"
                      :title="item.title"
                      @mouseenter="mentionActiveIndex = idx"
                      @click="selectMentionItem(item)"
                    >
                      <BookOpen :size="14" :stroke-width="1.85" class="mention-item-icon" aria-hidden="true" />
                      <span class="mention-item-title">{{ item.title }}</span>
                      <span v-if="item.count > 0" class="mention-item-meta">{{ item.count }} 板块</span>
                      <Check v-if="isRefSelected(item)" :size="14" :stroke-width="2.2" class="mention-item-check" aria-hidden="true" />
                    </button>
                  </div>

                  <div v-if="filteredQuestionSets.length" class="mention-group" role="group" aria-label="题库">
                    <div class="mention-group-label">题库</div>
                    <button
                      v-for="(item, idx) in filteredQuestionSets"
                      :id="mentionOptionId(item)"
                      :key="`SET-${item.id}`"
                      type="button"
                      class="mention-item"
                      :class="{
                        'is-highlighted': mentionActiveIndex === filteredResources.length + idx,
                        'is-selected': isRefSelected(item),
                      }"
                      role="option"
                      :aria-selected="isRefSelected(item)"
                      :title="item.title"
                      @mouseenter="mentionActiveIndex = filteredResources.length + idx"
                      @click="selectMentionItem(item)"
                    >
                      <ListChecks :size="14" :stroke-width="1.85" class="mention-item-icon" aria-hidden="true" />
                      <span class="mention-item-title">{{ item.title }}</span>
                      <span class="mention-item-meta">{{ item.count }} 题</span>
                      <Check v-if="isRefSelected(item)" :size="14" :stroke-width="2.2" class="mention-item-check" aria-hidden="true" />
                    </button>
                  </div>
                </div>

                <div class="mention-foot">
                  <span>未引用时默认检索全部讲义</span>
                  <span class="mention-foot-keys">↑↓ 选择 · Enter 确认</span>
                </div>
              </div>

              <div v-if="selectedRefs.length || attachments.length" class="composer-chips">
                <span
                  v-for="(refItem, ri) in selectedRefs"
                  :key="`${refItem.type}-${refItem.id}`"
                  class="composer-chip is-reference"
                  :class="refItem.type === 'RESOURCE' ? 'is-ref-resource' : 'is-ref-question-set'"
                  :title="`${refItem.type === 'RESOURCE' ? '引用讲义' : '引用题库'}：${refItem.title}`"
                >
                  <component :is="refItem.type === 'RESOURCE' ? BookOpen : ListChecks" :size="12" aria-hidden="true" />
                  <span class="composer-ref-tag">{{ refItem.type === 'RESOURCE' ? '讲义' : '题库' }}</span>
                  <span class="composer-chip-name">{{ refItem.title }}</span>
                  <button
                    type="button"
                    class="composer-chip-remove"
                    :aria-label="`移除引用：${refItem.title}`"
                    @click="removeReference(ri)"
                  >
                    <X :size="12" aria-hidden="true" />
                  </button>
                </span>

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

              <div class="composer-grid">
                <button
                  type="button"
                  class="composer-attach-btn"
                  :disabled="uploadingCount > 0"
                  :title="uploadingCount > 0 ? `正在上传 (${uploadingCount})…` : '添加附件（文档 / 图片 / 代码）'"
                  :aria-label="uploadingCount > 0 ? `正在上传 (${uploadingCount}) 个附件` : '添加附件'"
                  @click="fileInputRef?.click()"
                >
                  <span v-if="uploadingCount > 0" class="attach-upload-count">{{ uploadingCount }}</span>
                  <Plus v-else :size="18" :stroke-width="1.9" aria-hidden="true" />
                </button>
                <input
                  ref="fileInputRef"
                  type="file"
                  class="attach-input"
                  multiple
                  :accept="ACCEPT_TYPES"
                  @change="onFilesChosen"
                />

                <div ref="inputWrapRef" class="composer-input-wrap">
                  <textarea
                    ref="textareaRef"
                    v-model="draft"
                    class="composer-textarea"
                    rows="1"
                    maxlength="1000"
                    role="combobox"
                    aria-autocomplete="list"
                    aria-haspopup="listbox"
                    :aria-expanded="mentionOpen"
                    :aria-controls="mentionOpen ? 'assistant-mention-listbox' : undefined"
                    :aria-activedescendant="activeMentionOptionId"
                    :placeholder="aiConfigStore.isConfigured
                      ? '输入问题，或 @ 引用讲义与题库'
                      : '请先配置个人 API 密钥与模型后开始提问'"
                    @input="onTextareaInput"
                    @click="updateMentionTrigger"
                    @keyup="onTextareaKeyup"
                    @keydown="onTextareaKeydown"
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
                    :title="streaming ? '加入发送队列' : '发送提问（Enter）'"
                    :aria-label="streaming ? '加入发送队列' : '发送提问'"
                    :disabled="!draft.trim() || uploadingCount > 0 || loadingSession || !aiConfigStore.isConfigured"
                    @click="send"
                  >
                    <ArrowUp :size="16" :stroke-width="2.3" aria-hidden="true" />
                  </button>
                </div>
              </div>
            </div>
          </div>

          <!-- 空状态下方静谧三行快捷引导 -->
          <div v-if="isEmptyWelcome" class="starter-row" role="group" aria-label="快捷提问">
            <button
              v-for="starter in STARTER_PROMPTS"
              :key="starter.title"
              type="button"
              class="starter-chip"
              @click="applyStarter(starter.prompt)"
            >
              <component :is="starter.icon" :size="16" :stroke-width="1.75" aria-hidden="true" />
              <span>{{ starter.title }}</span>
            </button>
          </div>
        </div>
      </div>
    </div>

    <!-- 会话「···」独立浮层菜单 -->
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
  BookOpen,
  Check,
  ChevronDown,
  ChevronRight,
  Clock,
  Copy,
  FileText,
  GitCompareArrows,
  Image as ImageIcon,
  ListChecks,
  MoreHorizontal,
  PanelLeft,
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
  fetchAssistantReferences,
  fetchAssistantSessions,
  fetchSessionMessages,
  renameAssistantSession,
  uploadAssistantAttachment,
  type AskHistoryItem,
  type AssistantAttachment,
  type AssistantReferenceItem,
  type AssistantReferenceOptionsVO,
  type QaHistoryItem,
  type QaSessionVO,
  type SnippetVO,
} from '@/api/assistant'
import type { SubjectVO } from '@/api/subject'
import { useAiConfigStore } from '@/stores/aiConfig'
import { effortLabelOf, type ReasoningEffort } from '@/utils/aiProvider'

interface ThinkingStep {
  id: string
  status: 'running' | 'done'
  label: string
  detail?: string
  startedAt: number
  durationSec?: number
  expanded: boolean
}

interface Turn {
  question: string
  attachments: AssistantAttachment[]
  references: AssistantReferenceItem[]
  answer: string
  sources: SnippetVO[]
  streaming: boolean
  error: string
  time?: string
  modelLabel?: string | null
  steps: ThinkingStep[]
  reasoning: string
  thinkingStartedAt: number | null
  thinkingEndedAt: number | null
  thinkingExpanded: boolean
  userToggledThinking: boolean
  reasoningExpanded: boolean
  userToggledReasoning: boolean
}

interface PendingMessage {
  question: string
  attachments: AssistantAttachment[]
  references: AssistantReferenceItem[]
}

const STARTER_PROMPTS = [
  {
    icon: BookOpen,
    title: '梳理本课程核心知识框架与高频考点',
    prompt: '请帮我梳理本学科的核心知识体系和常见高频考点。',
  },
  {
    icon: GitCompareArrows,
    title: '对比容易混淆的核心概念与原理区别',
    prompt: '请列出本学科中最容易混淆的几组核心概念，并用对比表讲清区别。',
  },
  {
    icon: Sparkles,
    title: '结合重点出题自测并给出分步讲解',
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
const MAX_REFERENCES = 10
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
const textareaRef = ref<HTMLTextAreaElement | null>(null)
const composerBoxRef = ref<HTMLElement | null>(null)
const inputWrapRef = ref<HTMLElement | null>(null)
const composerExpanded = ref(false)
let savedInlineInputWidth = 0
let textMeasureCtx: CanvasRenderingContext2D | null | undefined

// ---- 「@」引用讲义与题库 ----
const refOptions = ref<AssistantReferenceOptionsVO>({ resources: [], questionSets: [] })
const refsLoaded = ref(false)
const refsLoading = ref(false)
const refsError = ref('')
const selectedRefs = ref<AssistantReferenceItem[]>([])
const mentionOpen = ref(false)
const mentionQuery = ref('')
const mentionRange = ref<{ start: number; end: number } | null>(null)
const mentionActiveIndex = ref(0)
const mentionPlacement = ref<'up' | 'down'>('up')
const mentionMaxHeight = ref(300)
const mentionPopoverRef = ref<HTMLElement | null>(null)
let refLoadVersion = 0

// ---- 历史对话常驻可收展侧栏与「···」菜单 ----
const historyOpen = ref(true)
const searchOpen = ref(false)
const searchInputRef = ref<HTMLInputElement | null>(null)
const sessionQuery = ref('')
const sessionId = ref<number | null>(null)
const currentSessionTitle = ref('')
const sessions = ref<QaSessionVO[]>([])
const nowMs = ref(Date.now())
let thinkingClockTimer: number | null = null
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

const isEmptyWelcome = computed(
  () => !turns.length && !conversationError.value && !loadingSession.value,
)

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
  if (currentSessionTitle.value) {
    return currentSessionTitle.value
  }
  if (turns.length) {
    return turns[0].question.slice(0, 20)
  }
  return '新对话'
})

function upsertLocalSession(id: number, title: string): void {
  const existing = sessions.value.find((s) => s.id === id)
  const nowIso = new Date().toISOString()
  if (existing) {
    existing.title = title
    existing.updatedAt = nowIso
    return
  }
  sessions.value = [{ id, title, createdAt: nowIso, updatedAt: nowIso }, ...sessions.value]
}

function startThinkingClock(): void {
  if (thinkingClockTimer !== null) return
  nowMs.value = Date.now()
  thinkingClockTimer = window.setInterval(() => {
    nowMs.value = Date.now()
    if (!turns.some((t) => t.streaming)) {
      stopThinkingClock()
    }
  }, 1000)
}

function stopThinkingClock(): void {
  if (thinkingClockTimer !== null) {
    window.clearInterval(thinkingClockTimer)
    thinkingClockTimer = null
  }
}

function hasThinkingTrace(turn: Turn): boolean {
  return turn.steps.length > 0 || Boolean(turn.reasoning) || (turn.streaming && !turn.answer)
}

function turnElapsedSec(turn: Turn): number {
  if (turn.thinkingStartedAt == null) return 0
  const end = turn.thinkingEndedAt ?? nowMs.value
  return Math.max(0, Math.floor((end - turn.thinkingStartedAt) / 1000))
}

function formatThinkingSeconds(sec: number): string {
  if (sec < 60) return `${sec}s`
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return `${m}m ${s}s`
}

function thinkingHeaderLabel(turn: Turn): string {
  if (turn.streaming && !turn.answer && !turn.error) return '思考中'
  return '已思考'
}

function stepHasExpandableDetail(turn: Turn, step: ThinkingStep): boolean {
  if (step.id === 'thinking') return Boolean(turn.reasoning)
  return Boolean(step.detail)
}

function isStepExpanded(turn: Turn, step: ThinkingStep): boolean {
  return step.id === 'thinking' ? turn.reasoningExpanded : step.expanded
}

function formatStepLabel(turn: Turn, step: ThinkingStep): string {
  if (step.id === 'thinking') {
    if (step.status === 'running') {
      const sec = Math.max(0, Math.floor((nowMs.value - step.startedAt) / 1000))
      return sec > 0 ? `模型深度思考中 ${formatThinkingSeconds(sec)}` : '模型深度思考中…'
    }
    const sec = step.durationSec ?? 0
    if (turn.reasoning) {
      return sec > 0 ? `已完成深度思考 · ${formatThinkingSeconds(sec)}` : '已完成深度思考'
    }
    return sec > 0 ? `已完成思路组织 · ${formatThinkingSeconds(sec)}` : step.label
  }
  return step.label
}

function toggleTurnThinking(turn: Turn): void {
  turn.userToggledThinking = true
  turn.thinkingExpanded = !turn.thinkingExpanded
}

function toggleStepDetail(turn: Turn, step: ThinkingStep): void {
  if (step.id === 'thinking') {
    turn.userToggledReasoning = true
    turn.reasoningExpanded = !turn.reasoningExpanded
  } else {
    step.expanded = !step.expanded
  }
}

const allResourceItems = computed<AssistantReferenceItem[]>(() =>
  refOptions.value.resources.map((r) => ({
    type: 'RESOURCE',
    id: r.id,
    title: r.title,
    count: r.blockCount,
  })),
)

const allQuestionSetItems = computed<AssistantReferenceItem[]>(() =>
  refOptions.value.questionSets.map((s) => ({
    type: 'QUESTION_SET',
    id: s.id,
    title: s.title,
    count: s.questionCount,
  })),
)

const hasAnyReferenceOption = computed(
  () => allResourceItems.value.length > 0 || allQuestionSetItems.value.length > 0,
)

const filteredResources = computed(() => {
  const q = mentionQuery.value.trim().toLowerCase()
  if (!q) return allResourceItems.value
  return allResourceItems.value.filter((item) => item.title.toLowerCase().includes(q))
})

const filteredQuestionSets = computed(() => {
  const q = mentionQuery.value.trim().toLowerCase()
  if (!q) return allQuestionSetItems.value
  return allQuestionSetItems.value.filter((item) => item.title.toLowerCase().includes(q))
})

const flatMentionItems = computed<AssistantReferenceItem[]>(() => [
  ...filteredResources.value,
  ...filteredQuestionSets.value,
])

const activeMentionOptionId = computed(() => {
  if (!mentionOpen.value) return undefined
  const active = flatMentionItems.value[mentionActiveIndex.value]
  return active ? mentionOptionId(active) : undefined
})

function mentionOptionId(item: AssistantReferenceItem): string {
  return `mention-opt-${item.type.toLowerCase()}-${item.id}`
}

function isRefSelected(item: AssistantReferenceItem): boolean {
  return selectedRefs.value.some((r) => r.type === item.type && r.id === item.id)
}

async function loadReferenceOptions(): Promise<void> {
  const sid = subjectId.value
  if (!Number.isFinite(sid)) return
  const ver = ++refLoadVersion
  refsLoading.value = true
  refsError.value = ''
  try {
    const data = await fetchAssistantReferences(sid)
    if (ver !== refLoadVersion) return
    refOptions.value = {
      resources: Array.isArray(data?.resources) ? data.resources : [],
      questionSets: Array.isArray(data?.questionSets) ? data.questionSets : [],
    }
    refsLoaded.value = true
  } catch (cause) {
    if (ver !== refLoadVersion) return
    refsError.value = cause instanceof Error ? cause.message : '加载讲义与题库清单失败'
  } finally {
    if (ver === refLoadVersion) refsLoading.value = false
  }
}

function estimateTextWidthFallback(value: string): number {
  let width = 0
  for (const ch of value) {
    width += ch.charCodeAt(0) > 127 ? 15 : 8.5
  }
  return width
}

function measureSingleLineWidth(value: string, el: HTMLTextAreaElement): number {
  if (!value) return 0
  if (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent)) {
    return estimateTextWidthFallback(value)
  }
  try {
    if (textMeasureCtx === undefined) {
      const canvas = document.createElement('canvas')
      textMeasureCtx = canvas.getContext('2d')
    }
    if (textMeasureCtx) {
      const style = window.getComputedStyle(el)
      const font = style.font || `${style.fontWeight || '400'} ${style.fontSize || '15px'} ${style.fontFamily || 'sans-serif'}`
      textMeasureCtx.font = font
      const measured = textMeasureCtx.measureText(value).width
      if (Number.isFinite(measured) && measured > 0) return measured
    }
  } catch {
    // 非图形环境（如 JSDOM）回落按字符宽度估算
  }
  return estimateTextWidthFallback(value)
}

function maxExpandedTextareaHeight(): number {
  const vh = typeof window !== 'undefined' ? window.innerHeight : 900
  return Math.min(240, Math.max(120, Math.floor(vh * 0.34)))
}

function applyTextareaHeight(el: HTMLTextAreaElement): void {
  el.style.height = '24px'
  const cap = composerExpanded.value ? maxExpandedTextareaHeight() : 144
  const next = Math.min(cap, Math.max(24, el.scrollHeight || 24))
  el.style.height = `${next}px`
}

function syncTextareaHeight(): void {
  const el = textareaRef.value
  if (!el) return
  const text = draft.value
  if (!text) {
    composerExpanded.value = false
    el.style.height = '24px'
    return
  }

  let nextExpanded = composerExpanded.value
  if (text.includes('\n')) {
    nextExpanded = true
  } else if (!composerExpanded.value) {
    const inlineW = inputWrapRef.value?.clientWidth ?? 0
    if (inlineW > 0) savedInlineInputWidth = inlineW
    el.style.height = '24px'
    const wrapped = (el.scrollHeight || 0) > 32
    const measuredW = measureSingleLineWidth(text, el)
    if (wrapped || (inlineW > 0 ? measuredW >= inlineW - 14 : measuredW >= 280)) {
      nextExpanded = true
    }
  } else {
    const inlineW = savedInlineInputWidth > 0
      ? savedInlineInputWidth
      : Math.max(220, (composerBoxRef.value?.clientWidth ?? 0) - 310)
    const measuredW = measureSingleLineWidth(text, el)
    const collapseLimit = savedInlineInputWidth > 0 ? Math.max(80, inlineW - 44) : 220
    if (measuredW < collapseLimit) {
      nextExpanded = false
    }
  }

  if (nextExpanded !== composerExpanded.value) {
    composerExpanded.value = nextExpanded
    void nextTick(() => {
      if (textareaRef.value) applyTextareaHeight(textareaRef.value)
      if (mentionOpen.value) updateMentionPlacement()
    })
    return
  }
  applyTextareaHeight(el)
  if (mentionOpen.value) updateMentionPlacement()
}

function updateMentionPlacement(): void {
  const box = composerBoxRef.value
  if (!box) return
  const rect = box.getBoundingClientRect()
  const vh = window.innerHeight || 900
  const spaceAbove = Math.max(0, rect.top - 64)
  const spaceBelow = Math.max(0, vh - rect.bottom - 16)

  if (isEmptyWelcome.value) {
    mentionPlacement.value = spaceBelow < 220 && spaceAbove > spaceBelow ? 'up' : 'down'
  } else {
    mentionPlacement.value = spaceAbove < 220 && spaceBelow > spaceAbove ? 'down' : 'up'
  }
  const available = mentionPlacement.value === 'down' ? spaceBelow : spaceAbove
  mentionMaxHeight.value = Math.min(320, Math.max(160, Math.floor(available - 12)))
}

function closeMentionPopover(): void {
  mentionOpen.value = false
  mentionQuery.value = ''
  mentionRange.value = null
  mentionActiveIndex.value = 0
}

function updateMentionTrigger(): void {
  const el = textareaRef.value
  if (!el) return
  const text = draft.value
  const caret = typeof el.selectionStart === 'number' ? el.selectionStart : text.length
  const before = text.slice(0, caret)
  const lastHalf = before.lastIndexOf('@')
  const lastFull = before.lastIndexOf('＠')
  const atIdx = Math.max(lastHalf, lastFull)
  if (atIdx < 0) {
    if (mentionOpen.value) closeMentionPopover()
    return
  }
  // 避免在邮箱等英文单词中间（如 a@b.com）误触发；允许行首、空格、标点及中文字符后直接输入 @
  if (atIdx > 0 && /[A-Za-z0-9._-]/.test(before[atIdx - 1])) {
    if (mentionOpen.value) closeMentionPopover()
    return
  }
  const query = before.slice(atIdx + 1)
  if (/\s/.test(query) || query.length > 40) {
    if (mentionOpen.value) closeMentionPopover()
    return
  }

  mentionRange.value = { start: atIdx, end: caret }
  mentionQuery.value = query
  mentionActiveIndex.value = 0
  if (!mentionOpen.value) {
    mentionOpen.value = true
    if (!refsLoaded.value && !refsLoading.value) {
      void loadReferenceOptions()
    }
  }
  void nextTick(updateMentionPlacement)
}

function scrollActiveMentionIntoView(): void {
  void nextTick(() => {
    const active = flatMentionItems.value[mentionActiveIndex.value]
    if (!active) return
    const btn = document.getElementById(mentionOptionId(active))
    btn?.scrollIntoView?.({ block: 'nearest' })
  })
}

function selectMentionItem(item: AssistantReferenceItem): void {
  const existingIdx = selectedRefs.value.findIndex((r) => r.type === item.type && r.id === item.id)
  if (existingIdx >= 0) {
    selectedRefs.value.splice(existingIdx, 1)
  } else {
    if (selectedRefs.value.length >= MAX_REFERENCES) {
      ElMessage.warning(`单条消息最多引用 ${MAX_REFERENCES} 项讲义或题库`)
      return
    }
    selectedRefs.value.push(item)
  }

  const range = mentionRange.value
  let nextCaret = draft.value.length
  if (range) {
    const before = draft.value.slice(0, range.start)
    const after = draft.value.slice(range.end)
    const cleanAfter = before.endsWith(' ') && after.startsWith(' ') ? after.slice(1) : after
    draft.value = before + cleanAfter
    nextCaret = before.length
  }

  closeMentionPopover()
  void nextTick(() => {
    const el = textareaRef.value
    if (el) {
      el.focus()
      el.setSelectionRange?.(nextCaret, nextCaret)
    }
    syncTextareaHeight()
  })
}

function removeReference(index: number): void {
  selectedRefs.value.splice(index, 1)
  void nextTick(syncTextareaHeight)
}

function onTextareaInput(): void {
  syncTextareaHeight()
  updateMentionTrigger()
}

function onTextareaKeyup(e: KeyboardEvent): void {
  if (e.key === 'ArrowLeft' || e.key === 'ArrowRight' || e.key === 'Home' || e.key === 'End') {
    updateMentionTrigger()
  }
}

function onTextareaKeydown(e: KeyboardEvent): void {
  if (e.isComposing || e.keyCode === 229) return

  if (mentionOpen.value) {
    if (e.key === 'ArrowDown') {
      e.preventDefault()
      const total = flatMentionItems.value.length
      if (total > 0) {
        mentionActiveIndex.value = (mentionActiveIndex.value + 1) % total
        scrollActiveMentionIntoView()
      }
      return
    }
    if (e.key === 'ArrowUp') {
      e.preventDefault()
      const total = flatMentionItems.value.length
      if (total > 0) {
        mentionActiveIndex.value = (mentionActiveIndex.value - 1 + total) % total
        scrollActiveMentionIntoView()
      }
      return
    }
    if ((e.key === 'Enter' && !e.shiftKey && !e.ctrlKey && !e.altKey && !e.metaKey) || e.key === 'Tab') {
      e.preventDefault()
      const active = flatMentionItems.value[mentionActiveIndex.value]
      if (active) {
        selectMentionItem(active)
      } else {
        closeMentionPopover()
      }
      return
    }
    if (e.key === 'Escape') {
      e.preventDefault()
      e.stopPropagation()
      closeMentionPopover()
      return
    }
  }

  if (e.key === 'Enter' && !e.shiftKey && !e.ctrlKey && !e.altKey && !e.metaKey) {
    e.preventDefault()
    send()
  }
}

function handleWindowResize(): void {
  if (!composerExpanded.value) {
    const inlineW = inputWrapRef.value?.clientWidth ?? 0
    if (inlineW > 0) savedInlineInputWidth = inlineW
  } else {
    savedInlineInputWidth = 0
  }
  syncTextareaHeight()
  if (mentionOpen.value) updateMentionPlacement()
}

function toggleHistoryDrawer(): void {
  historyOpen.value = !historyOpen.value
  if (!historyOpen.value) closeSessionMenu()
}

function toggleSessionSearch(): void {
  searchOpen.value = !searchOpen.value
  if (searchOpen.value) {
    void nextTick(() => searchInputRef.value?.focus())
  } else {
    sessionQuery.value = ''
  }
}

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
  currentSessionTitle.value = ''
  loadingSession.value = false
  stopThinkingClock()
}

async function openSession(s: QaSessionVO): Promise<void> {
  closeSessionMenu()
  if (s.id === sessionId.value && !loadingSession.value) return
  resetConversation()
  const seq = conversationSeq
  sessionId.value = s.id
  currentSessionTitle.value = s.title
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
  closeSessionMenu()
  closeMentionPopover()
  resetConversation()
  attachments.value = []
  selectedRefs.value = []
  void nextTick(syncTextareaHeight)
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
    if (sessionId.value === s.id) currentSessionTitle.value = title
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
    references: [],
    answer: item.answer || '',
    sources: item.sources || [],
    streaming: false,
    error: '',
    time: formatTime(item.createdAt),
    modelLabel: item.modelLabel,
    steps: [],
    reasoning: '',
    thinkingStartedAt: null,
    thinkingEndedAt: null,
    thinkingExpanded: false,
    userToggledThinking: false,
    reasoningExpanded: false,
    userToggledReasoning: false,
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
  void nextTick(syncTextareaHeight)
  if (aiConfigStore.isConfigured) {
    send()
  } else {
    drawerOpen.value = true
  }
}

function send(): void {
  if (!aiConfigStore.isConfigured) {
    drawerOpen.value = true
    return
  }
  const question = draft.value.trim()
  if (!question || uploadingCount.value > 0 || loadingSession.value) return
  closeMentionPopover()
  const message: PendingMessage = {
    question,
    attachments: attachments.value.splice(0),
    references: selectedRefs.value.splice(0),
  }
  draft.value = ''
  void nextTick(syncTextareaHeight)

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

  const startedAt = Date.now()
  const turn = reactive<Turn>({
    question: message.question,
    attachments: message.attachments,
    references: message.references,
    answer: '',
    sources: [],
    streaming: true,
    error: '',
    modelLabel: snapshotLabel,
    steps: [],
    reasoning: '',
    thinkingStartedAt: startedAt,
    thinkingEndedAt: null,
    thinkingExpanded: true,
    userToggledThinking: false,
    reasoningExpanded: false,
    userToggledReasoning: false,
  })
  turns.push(turn)
  startThinkingClock()
  scrollToBottom()

  const body = {
    question: message.question,
    sessionId: sessionId.value,
    history,
    attachments: message.attachments.map((a) => ({ id: a.id, url: a.url, name: a.name })),
    references: message.references.map((r) => ({ type: r.type, id: r.id })),
    providerId: sel?.provider.id ?? null,
    model: sel?.model ?? null,
    reasoningEffort: effort,
  }
  start(assistantAskUrl(subjectId.value), body, {
    onEvent(event, data) {
      if (event === 'stage') {
        try {
          const parsed = JSON.parse(data) as {
            id: string
            status: 'running' | 'done'
            label: string
            detail?: string
          }
          const now = Date.now()
          const existing = turn.steps.find((s) => s.id === parsed.id)
          if (existing) {
            existing.status = parsed.status
            existing.label = parsed.label
            if (parsed.detail !== undefined) existing.detail = parsed.detail
            if (parsed.status === 'done') {
              existing.durationSec = Math.max(0, Math.round((now - existing.startedAt) / 1000))
            }
          } else {
            turn.steps.push({
              id: parsed.id,
              status: parsed.status,
              label: parsed.label,
              detail: parsed.detail,
              startedAt: now,
              durationSec: parsed.status === 'done' ? 0 : undefined,
              expanded: false,
            })
          }
          scrollToBottom()
        } catch {
          // 忽略格式异常的阶段事件
        }
      } else if (event === 'reasoning') {
        turn.reasoning += data
        if (!turn.userToggledReasoning) {
          turn.reasoningExpanded = true
        }
        scrollToBottom()
      } else if (event === 'session') {
        try {
          const parsed = JSON.parse(data) as { id: number; title?: string; modelLabel?: string }
          sessionId.value = parsed.id
          if (parsed.title) {
            currentSessionTitle.value = parsed.title
            upsertLocalSession(parsed.id, parsed.title)
          }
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
        if (turn.thinkingEndedAt === null) {
          turn.thinkingEndedAt = Date.now()
          if (!turn.userToggledReasoning) {
            turn.reasoningExpanded = false
          }
        }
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
      const finishedAt = Date.now()
      turn.streaming = false
      if (turn.thinkingEndedAt === null) {
        turn.thinkingEndedAt = finishedAt
      }
      if (!turn.error) {
        for (const step of turn.steps) {
          if (step.status === 'running') {
            step.status = 'done'
            step.durationSec = Math.max(0, Math.round((finishedAt - step.startedAt) / 1000))
          }
        }
        if (turn.answer && !turn.userToggledThinking) {
          turn.thinkingExpanded = false
        }
      }
      if (!turns.some((t) => t.streaming)) {
        stopThinkingClock()
      }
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
      const attachment = await uploadAssistantAttachment(file, subjectId.value)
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

function onDocumentClick(e: MouseEvent): void {
  if (menuSession.value) closeSessionMenu()
  if (mentionOpen.value) {
    const target = e.target as Node | null
    const insideMention = target != null && (
      mentionPopoverRef.value?.contains(target) || target === textareaRef.value
    )
    if (!insideMention) closeMentionPopover()
  }
}

function onDocumentKeydown(e: KeyboardEvent): void {
  if (e.key !== 'Escape') return
  if (mentionOpen.value) {
    closeMentionPopover()
  } else if (menuSession.value) {
    closeSessionMenu()
  } else if (searchOpen.value) {
    searchOpen.value = false
    sessionQuery.value = ''
  }
}

onMounted(() => {
  document.addEventListener('click', onDocumentClick)
  document.addEventListener('keydown', onDocumentKeydown)
  window.addEventListener('resize', handleWindowResize)
  void refreshSessions()
  void loadReferenceOptions()
  void aiConfigStore.ensureLoaded()
  if (route.query.config === '1') {
    drawerOpen.value = true
  }
  syncTextareaHeight()
})

onBeforeUnmount(() => {
  stopThinkingClock()
  document.removeEventListener('click', onDocumentClick)
  document.removeEventListener('keydown', onDocumentKeydown)
  window.removeEventListener('resize', handleWindowResize)
})

watch(
  () => route.query.config,
  (val) => {
    if (val === '1') drawerOpen.value = true
  },
)

watch(subjectId, (id) => {
  if (!Number.isFinite(id)) return
  searchOpen.value = false
  sessionQuery.value = ''
  closeSessionMenu()
  closeMentionPopover()
  resetConversation()
  attachments.value = []
  selectedRefs.value = []
  refOptions.value = { resources: [], questionSets: [] }
  refsLoaded.value = false
  refsError.value = ''
  draft.value = ''
  sessions.value = []
  void nextTick(syncTextareaHeight)
  void refreshSessions()
  void loadReferenceOptions()
})
</script>

<style scoped>
/* ============================================================================
   AI 助教全屏沉浸布局：常驻可收展会话栏 + 满屏纯白画布 + 零聚焦光晕胶囊输入
   ============================================================================ */
.assistant-view {
  /* 100% 继承全局方案 C 精雕三层明度阶梯，输入框保持纯净简约无流光 */
  --rail-surface: var(--bg-page);
  --user-bubble-bg: var(--surface-raised);
  --user-bubble-border: var(--border-200);
  --pill-shadow: var(--shadow-card);
  --ai-shadow-pop: var(--shadow-float);

  --text-400: var(--text-500);
  --muted-fg: var(--text-500);
  --assistant-primary-fg: var(--btn-primary-fg);

  --warn-surface: var(--accent-100);
  --warn-border: var(--border-200);
  --warn-text: var(--accent-700);

  display: flex;
  flex-direction: column;
  width: 100%;
  height: 100%;
  min-height: 0;
  color: var(--text-900);
  background: var(--bg-surface);
}

.assistant-stage {
  position: relative;
  flex: 1 1 auto;
  min-height: 0;
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: row;
  background: var(--bg-surface);
  overflow: hidden;
}

/* ==================== 左侧常驻可收展会话历史栏 ==================== */
.session-rail {
  --sess-w: clamp(238px, 17.5vw, 266px);
  width: 0;
  flex: 0 0 0;
  height: 100%;
  padding: 10px 0 12px;
  background: var(--rail-surface);
  border-right: 1px solid transparent;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  opacity: 0;
  pointer-events: none;
  transition:
    width 240ms cubic-bezier(0.22, 1, 0.36, 1),
    flex-basis 240ms cubic-bezier(0.22, 1, 0.36, 1),
    padding 240ms cubic-bezier(0.22, 1, 0.36, 1),
    border-color 240ms ease,
    opacity 180ms ease;
}

.assistant-stage.is-sessions-open .session-rail {
  width: var(--sess-w);
  flex-basis: var(--sess-w);
  padding: 10px 12px 12px;
  border-right-color: var(--border-100);
  opacity: 1;
  pointer-events: auto;
}

.session-rail-head {
  height: 36px;
  padding: 0 2px 0 8px;
  margin-bottom: 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-shrink: 0;
}

.session-rail-title {
  font-size: 15.5px;
  font-weight: 700;
  letter-spacing: -0.015em;
  color: var(--text-900);
  white-space: nowrap;
}

.session-rail-actions {
  display: flex;
  align-items: center;
  gap: 2px;
}

.rail-icon-btn {
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  display: grid;
  place-items: center;
  color: var(--text-500);
  cursor: pointer;
  flex-shrink: 0;
  transition: background-color 140ms ease, color 140ms ease;
}

.rail-icon-btn:hover {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.rail-new-chat-btn {
  width: 100%;
  height: 38px;
  padding: 0 10px;
  margin-bottom: 8px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
  font-weight: 500;
  color: var(--text-900);
  cursor: pointer;
  flex-shrink: 0;
  white-space: nowrap;
  transition: background-color 140ms ease;
}

.rail-new-chat-btn:hover { background: var(--surface-sunken); }
.rail-new-chat-btn svg { color: var(--text-700); flex-shrink: 0; }

.session-rail-search {
  margin-bottom: 10px;
  flex-shrink: 0;
}

.rail-search-box {
  height: 36px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-500);
}

.rail-search-box input {
  width: 100%;
  min-width: 0;
  border: 0;
  outline: none;
  box-shadow: none;
  background: transparent;
  color: var(--text-900);
  font-size: 13px;
}

.rail-search-box input::placeholder {
  color: var(--text-400);
  opacity: 1;
}

.session-scroll {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding-bottom: 16px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  scrollbar-width: thin;
  scrollbar-color: var(--border-200) transparent;
}

.session-group-label {
  padding: 10px 10px 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-500);
}

.rail-empty {
  padding: 20px 10px;
  text-align: center;
  font-size: 13px;
  color: var(--muted-fg);
}

.rail-error {
  margin: 8px 4px;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--danger-200);
  background: var(--danger-50);
  color: var(--danger-600);
  font-size: 12.5px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.rail-retry-btn {
  align-self: flex-start;
  font-size: 12px;
  font-weight: 600;
  color: var(--danger-600);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.session-row {
  position: relative;
  display: flex;
  align-items: center;
  gap: 4px;
  min-height: 36px;
  padding: 2px 4px 2px 10px;
  border-radius: 8px;
  color: var(--text-700);
  transition: background-color 120ms ease, color 120ms ease;
}

.session-row:hover,
.session-row.is-menu-open {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.session-row.is-active {
  background: var(--primary-100);
  color: var(--primary-700);
  font-weight: 600;
}

.session-row-btn {
  flex: 1;
  min-width: 0;
  min-height: 32px;
  border: 0;
  background: transparent;
  text-align: left;
  font-size: 13.5px;
  color: inherit;
  cursor: pointer;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-more-btn {
  width: 26px;
  height: 26px;
  flex-shrink: 0;
  border: 0;
  border-radius: 6px;
  background: transparent;
  display: grid;
  place-items: center;
  color: var(--muted-fg);
  cursor: pointer;
  opacity: 0;
  transition: opacity 120ms ease, background-color 120ms ease, color 120ms ease;
}

.session-row:hover .session-more-btn,
.session-row:focus-within .session-more-btn,
.session-row.is-active .session-more-btn,
.session-row.is-menu-open .session-more-btn {
  opacity: 1;
}

.session-more-btn:hover {
  background: var(--border-200);
  color: var(--text-900);
}

.session-rename-input {
  width: 100%;
  height: 28px;
  padding: 0 8px;
  border-radius: 6px;
  border: 1px solid var(--primary-600);
  background: var(--bg-surface);
  color: var(--text-900);
  font-size: 13px;
  outline: none;
}

/* ==================== 右侧满屏对话画布 ==================== */
.chat-canvas {
  flex: 1 1 auto;
  min-width: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--bg-surface);
  overflow: hidden;
}

.chat-topbar {
  flex: 0 0 56px;
  height: 56px;
  padding: 10px clamp(16px, 2vw, 28px);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  background: var(--bg-surface);
  z-index: 10;
}

.chat-topbar-left,
.chat-topbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.chat-conv-title {
  margin: 0;
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-900);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.top-config-trigger {
  height: 34px;
  padding: 0 13px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  color: var(--text-700);
  font-size: 13px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: pointer;
  transition: background-color 140ms ease, border-color 140ms ease, color 140ms ease;
}

.top-config-trigger:hover {
  background: var(--primary-50);
  border-color: var(--primary-500);
  color: var(--text-900);
}

.top-config-trigger.is-unconfigured {
  background: var(--warn-surface);
  border-color: var(--warn-border);
  color: var(--warn-text);
}

.top-config-label {
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 999px;
  background: var(--success-600);
  flex-shrink: 0;
}

.top-config-trigger.is-unconfigured .status-dot {
  background: var(--warn-text);
}

/* ==================== 主对话区域 ==================== */
.chat-body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}

.chat-body.is-empty {
  justify-content: center;
  align-items: center;
  overflow-y: auto;
  padding: 24px clamp(24px, 4vw, 56px) 11vh;
}

.conversation-error {
  width: 100%;
  max-width: clamp(660px, 52vw, 820px);
  margin: 14px auto 0;
  padding: 11px 14px;
  border-radius: 9px;
  border: 1px solid var(--danger-200);
  background: var(--danger-50);
  color: var(--danger-600);
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.inline-action-link {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--primary-700);
  text-decoration: underline;
  text-underline-offset: 3px;
  white-space: nowrap;
}

/* 空态标题与三行静谧引导 */
.empty-welcome-head {
  width: 100%;
  max-width: clamp(620px, 48vw, 760px);
  margin: 0 auto clamp(22px, 2.4vw, 30px);
  text-align: center;
}

.empty-welcome-title {
  margin: 0;
  font-size: clamp(26px, 2.15vw, 32px);
  font-weight: 600;
  line-height: 1.3;
  letter-spacing: -0.02em;
  color: var(--text-900);
}

.starter-row {
  width: 100%;
  max-width: clamp(620px, 48vw, 760px);
  margin: 18px auto 0;
  padding-left: 16px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.starter-chip {
  max-width: 100%;
  padding: 9px 12px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: var(--text-500);
  font-size: 14px;
  font-weight: 400;
  display: inline-flex;
  align-items: center;
  gap: 12px;
  text-align: left;
  cursor: pointer;
  transition: background-color 140ms ease, color 140ms ease;
}

.starter-chip svg {
  flex-shrink: 0;
  color: var(--text-500);
  transition: color 140ms ease;
}

.starter-chip:hover {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.starter-chip:hover svg {
  color: var(--primary-600);
}

/* ==================== 一右一左多轮对话流 ==================== */
.chat-stream {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 16px clamp(24px, 4vw, 56px) 36px;
  outline: none;
  scrollbar-width: thin;
  scrollbar-color: var(--border-200) transparent;
}

.thread-loading {
  width: 100%;
  max-width: clamp(660px, 52vw, 820px);
  margin: 32px auto;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  color: var(--muted-fg);
}

.thread-track {
  width: 100%;
  max-width: clamp(660px, 52vw, 820px);
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 28px;
}

.turn-block {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.user-row {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
}

.user-msg {
  max-width: 78%;
  padding: 13px 18px;
  border-radius: 18px 18px 4px 18px;
  background: var(--user-bubble-bg);
  border: 1px solid var(--user-bubble-border);
  color: var(--text-900);
  font-size: 15px;
  line-height: 1.68;
  word-break: break-word;
  white-space: pre-wrap;
}

.user-msg-files {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 6px;
  max-width: 78%;
}

.user-file-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 240px;
  height: 24px;
  padding: 0 9px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  font-size: 11.5px;
  color: var(--text-700);
}

.user-file-pill.is-ref {
  border-color: var(--jade-ring);
  background: var(--jade-soft);
  color: var(--jade-700);
}

.user-pill-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ai-msg {
  display: flex;
  justify-content: flex-start;
}

.ai-msg-body {
  width: 100%;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
  font-size: 15px;
  line-height: 1.8;
  color: var(--text-900);
}

.sources-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sources-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.source-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 100%;
  height: 28px;
  padding: 0 11px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  font-size: 12px;
  color: var(--text-700);
  cursor: pointer;
  transition: border-color 130ms ease, background-color 130ms ease, color 130ms ease;
}

.source-pill:hover {
  border-color: var(--primary-500);
  color: var(--text-900);
}

.source-pill.is-selected {
  border-color: var(--jade-ring);
  background: var(--jade-soft);
  color: var(--text-900);
}

.source-index {
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 600;
  color: var(--jade-700);
}

.source-kind {
  color: var(--muted-fg);
  font-size: 11px;
}

.source-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 240px;
}

.source-excerpt-quote {
  padding: 10px 13px;
  border-radius: 9px;
  border: 1px solid var(--border-200);
  background: var(--surface-sunken);
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--text-700);
}

.source-excerpt-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 5px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-900);
}

.source-excerpt-link {
  font-size: 12px;
  font-weight: 500;
  color: var(--primary-700);
  white-space: nowrap;
}

.source-excerpt-link:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
}

.source-excerpt-quote p {
  margin: 0;
  white-space: pre-wrap;
}

/* ---- 分阶段思考进度（对齐极简缩进过程视图，零重边框卡片） ---- */
.thinking-block {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  margin-bottom: 4px;
}

.thinking-header {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 2px 6px 2px 0;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--muted-fg);
  font-size: 13.5px;
  font-weight: 500;
  line-height: 1.5;
  cursor: pointer;
  transition: color 130ms ease;
}

.thinking-header:hover {
  color: var(--text-900);
}

.thinking-block.is-active .thinking-title {
  color: var(--text-700);
}

.thinking-timer {
  font-variant-numeric: tabular-nums;
  font-size: 13px;
  color: var(--muted-fg);
}

.thinking-chevron {
  flex-shrink: 0;
  color: var(--muted-fg);
  transform: rotate(-90deg);
  transition: transform 150ms ease, color 130ms ease;
}

.thinking-block.is-open .thinking-chevron {
  transform: rotate(0deg);
}

.thinking-steps {
  width: 100%;
  padding: 6px 0 4px 16px;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.thinking-step {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 5px;
}

.thinking-step-row {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 1px 4px 1px 0;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--text-700);
  font-size: 13.5px;
  line-height: 1.55;
  text-align: left;
}

.thinking-step.is-running .thinking-step-row {
  color: var(--muted-fg);
}

.thinking-step-row.is-clickable {
  cursor: pointer;
  transition: color 130ms ease;
}

.thinking-step-row.is-clickable:hover {
  color: var(--text-900);
}

.thinking-step-text {
  word-break: break-word;
}

.thinking-step-chevron {
  flex-shrink: 0;
  color: var(--muted-fg);
  transition: transform 140ms ease, color 130ms ease;
}

.thinking-step-chevron.is-open {
  transform: rotate(90deg);
}

.thinking-detail {
  width: 100%;
  margin-left: 2px;
  padding: 4px 0 4px 12px;
  border-left: 2px solid var(--border-200);
  color: var(--muted-fg);
  font-size: 12.5px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.thinking-detail.is-reasoning {
  max-height: 180px;
  overflow-y: auto;
  padding-right: 6px;
  scrollbar-width: thin;
  scrollbar-color: var(--border-200) transparent;
}

.turn-pending {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--muted-fg);
}

.pending-dot {
  width: 7px;
  height: 7px;
  border-radius: 999px;
  background: var(--jade-600);
  box-shadow: 0 0 8px var(--jade-glow);
  animation: ai-pulse 1.2s ease-in-out infinite;
}

@keyframes ai-pulse {
  0%, 100% { opacity: 0.35; transform: scale(0.85); }
  50% { opacity: 1; transform: scale(1.1); }
}

.turn-error {
  padding: 10px 13px;
  border-radius: 8px;
  border: 1px solid var(--danger-200);
  background: var(--danger-50);
  color: var(--danger-600);
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.ai-msg-foot {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 12px;
  color: var(--muted-fg);
}

.foot-action-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 24px;
  padding: 0 7px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--muted-fg);
  font-size: 12px;
  cursor: pointer;
  transition: background-color 120ms ease, color 120ms ease;
}

.foot-action-btn:hover {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.turn-time-note,
.turn-model-note {
  font-family: var(--font-mono);
  font-size: 11px;
  color: var(--muted-fg);
}

/* ==================== 排队栏 ==================== */
.queued-bar {
  width: 100%;
  max-width: clamp(620px, 48vw, 760px);
  margin: 0 auto 8px;
  padding: 0 clamp(24px, 4vw, 56px);
}

.chat-body.is-empty .queued-bar { padding: 0; }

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
  height: 28px;
  padding: 0 8px 0 10px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  background: var(--surface-sunken);
  font-size: 12px;
  color: var(--text-700);
}

.queued-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 320px;
}

.queued-remove-btn {
  width: 18px;
  height: 18px;
  border-radius: 999px;
  display: grid;
  place-items: center;
  color: var(--muted-fg);
}

.queued-remove-btn:hover {
  background: var(--border-200);
  color: var(--text-900);
}

/* ==================== 自适应输入栏（单行紧凑胶囊 → 多行上输下栏，零外圈光晕） ==================== */
.composer-anchor {
  position: relative;
  z-index: 20;
  width: 100%;
  flex-shrink: 0;
  padding: 12px clamp(24px, 4vw, 56px) 22px;
  background: linear-gradient(to top, var(--bg-surface) 78%, transparent);
}

.chat-body.is-empty .composer-anchor {
  padding: 0;
  background: transparent;
}

.composer-box {
  position: relative;
  width: 100%;
  max-width: clamp(620px, 48vw, 760px);
  margin: 0 auto;
  padding: 9px 11px 9px 14px;
  border-radius: 29px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  box-shadow: var(--pill-shadow);
  display: flex;
  flex-direction: column;
  gap: 8px;
  transition: border-radius 160ms ease, padding 160ms ease;
}

.composer-box.has-chips,
.composer-box.is-expanded {
  border-radius: 22px;
}

.composer-box.is-expanded {
  padding: 13px 14px 10px 16px;
  gap: 10px;
}

/* ---- 「@」引用讲义与题库浮层菜单 ---- */
.mention-popover {
  position: absolute;
  left: 0;
  z-index: 60;
  width: min(400px, 100%);
  border-radius: 14px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  box-shadow: var(--ai-shadow-pop);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.mention-popover.is-up {
  bottom: calc(100% + 8px);
}

.mention-popover.is-down {
  top: calc(100% + 8px);
}

:global(html.dark .mention-popover) {
  background: #202024;
  border-color: #2f2f36;
  box-shadow: 0 20px 50px -10px rgba(0, 0, 0, 0.72);
}

.mention-scroll {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 6px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  scrollbar-width: thin;
  scrollbar-color: var(--border-200) transparent;
}

.mention-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.mention-group-label {
  padding: 4px 10px 3px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: var(--muted-fg);
}

.mention-item {
  width: 100%;
  min-height: 34px;
  padding: 6px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--text-700);
  font-size: 13px;
  display: flex;
  align-items: center;
  gap: 8px;
  text-align: left;
  cursor: pointer;
  transition: background-color 110ms ease, color 110ms ease;
}

.mention-item.is-highlighted,
.mention-item:hover {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.mention-item.is-selected {
  color: var(--jade-700);
}

.mention-item.is-selected.is-highlighted {
  background: var(--jade-soft);
}

.mention-item-icon {
  flex-shrink: 0;
  color: var(--muted-fg);
}

.mention-item.is-selected .mention-item-icon,
.mention-item-check {
  flex-shrink: 0;
  color: var(--jade-600);
}

.mention-item-title {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
}

.mention-item-meta {
  flex-shrink: 0;
  font-size: 11.5px;
  color: var(--muted-fg);
  font-variant-numeric: tabular-nums;
}

.mention-state {
  padding: 16px 14px;
  font-size: 13px;
  color: var(--muted-fg);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.mention-state.is-error {
  color: var(--danger-600);
}

.mention-retry-btn {
  padding: 4px 10px;
  border-radius: 6px;
  border: 1px solid var(--border-200);
  background: var(--bg-surface);
  color: var(--text-900);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.mention-retry-btn:hover {
  background: var(--surface-sunken);
}

.mention-foot {
  flex-shrink: 0;
  padding: 7px 12px;
  border-top: 1px solid var(--border-100);
  background: var(--surface-raised);
  font-size: 11.5px;
  color: var(--muted-fg);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

:global(html.dark .mention-foot) {
  border-top-color: #2f2f36;
  background: #18181c;
}

.mention-foot-keys {
  font-family: var(--font-mono);
  font-size: 11px;
  white-space: nowrap;
}

.composer-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding: 2px 4px 0;
}

.composer-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 26px;
  padding: 0 7px 0 10px;
  border-radius: 999px;
  border: 1px solid var(--border-200);
  background: var(--surface-sunken);
  font-size: 12px;
  color: var(--text-700);
}

.composer-chip.is-reference {
  border-color: var(--jade-ring);
  background: var(--jade-soft);
  color: var(--jade-700);
}

.composer-ref-tag {
  font-size: 11px;
  font-weight: 600;
  opacity: 0.82;
  flex-shrink: 0;
}

.composer-chip-name {
  max-width: 196px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.composer-chip-remove {
  width: 18px;
  height: 18px;
  border-radius: 999px;
  display: grid;
  place-items: center;
  color: var(--muted-fg);
  cursor: pointer;
}

.composer-chip.is-reference .composer-chip-remove {
  color: var(--jade-700);
}

.composer-chip-remove:hover {
  background: var(--border-200);
  color: var(--text-900);
}

.composer-chip.is-reference .composer-chip-remove:hover {
  background: var(--jade-ring);
  color: var(--text-900);
}

.attachment-error {
  padding: 0 8px;
  font-size: 12px;
  color: var(--danger-600);
}

/* 单一 CSS Grid：单行 [attach | input | actions]，展开 [input 全宽 / attach . actions] */
.composer-grid {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  grid-template-areas: 'attach input actions';
  align-items: center;
  column-gap: 8px;
  min-height: 38px;
}

.composer-box.is-expanded .composer-grid {
  grid-template-columns: auto minmax(0, 1fr) auto;
  grid-template-rows: auto auto;
  grid-template-areas:
    'input input input'
    'attach . actions';
  align-items: center;
  row-gap: 10px;
}

.composer-attach-btn {
  grid-area: attach;
  width: 38px;
  height: 38px;
  border: 0;
  border-radius: 999px;
  background: transparent;
  display: grid;
  place-items: center;
  color: var(--text-700);
  cursor: pointer;
  transition: background-color 130ms ease, color 130ms ease;
}

.composer-attach-btn:hover:not(:disabled) {
  background: var(--surface-sunken);
  color: var(--text-900);
}

.composer-attach-btn:disabled {
  opacity: 0.6;
  cursor: wait;
}

.attach-upload-count {
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 600;
  color: var(--primary-600);
}

.attach-input { display: none; }

.composer-input-wrap {
  grid-area: input;
  min-width: 0;
  width: 100%;
  display: flex;
  align-items: center;
  min-height: 38px;
  padding: 6px 2px;
}

.composer-box.is-expanded .composer-input-wrap {
  min-height: 44px;
  padding: 0 2px;
  align-items: stretch;
}

.composer-textarea {
  width: 100%;
  height: 24px;
  min-height: 24px;
  max-height: 144px;
  resize: none;
  border: 0;
  outline: none;
  box-shadow: none;
  background: transparent;
  color: var(--text-900);
  font-size: 15px;
  line-height: 24px;
  caret-color: var(--primary-600);
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: var(--border-200) transparent;
}

.composer-box.is-expanded .composer-textarea {
  max-height: min(240px, 34vh);
  padding-right: 4px;
}

.composer-textarea:focus,
.composer-textarea:focus-visible {
  outline: none;
  box-shadow: none;
}

.composer-textarea::placeholder {
  color: var(--text-400);
  opacity: 1;
}

.composer-bar-right {
  grid-area: actions;
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 38px;
}

.composer-send-circle {
  width: 38px;
  height: 38px;
  flex: 0 0 38px;
  border: 0;
  border-radius: 999px;
  display: grid;
  place-items: center;
  background: var(--primary-600);
  color: var(--assistant-primary-fg);
  cursor: pointer;
  transition: background-color 130ms ease, transform 140ms ease, opacity 130ms ease;
}

.composer-send-circle:hover:not(:disabled) {
  background: var(--primary-700);
  transform: translateY(-1px);
}

.composer-send-circle:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

@media (max-width: 1120px) {
  .session-rail { --sess-w: 224px; }
  .user-msg,
  .user-msg-files { max-width: 84%; }
}

@media (prefers-reduced-motion: reduce) {
  .session-rail,
  .pending-dot,
  .starter-chip,
  .composer-box,
  .mention-item,
  .thinking-chevron,
  .thinking-step-chevron,
  .composer-send-circle {
    animation: none;
    transition: none;
  }
}
</style>

<style scoped>
/* 挂载在 body 的会话「···」浮层菜单 */
.session-dropdown-menu {
  --menu-surface: #ffffff;
  --menu-border: #e8e8ec;
  --menu-shadow: 0 14px 36px -12px rgba(0, 0, 0, 0.16), 0 2px 6px rgba(0, 0, 0, 0.06);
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
  --menu-surface: #202024;
  --menu-border: #2f2f36;
  --menu-shadow: 0 20px 50px -10px rgba(0, 0, 0, 0.72);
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
  color: var(--text-900);
}

.session-menu-item.is-danger {
  color: var(--danger-600);
}

.session-menu-item.is-danger:hover {
  background: var(--danger-50);
  color: var(--danger-600);
}
</style>
