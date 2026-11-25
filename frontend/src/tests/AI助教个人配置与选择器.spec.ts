import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { UserAiConfigSnapshotVO } from '@/api/aiConfig'
import SubjectAssistantView from '@/views/subject/SubjectAssistantView.vue'
import { previewAiEndpoint } from '@/utils/aiProvider'

const mocks = vi.hoisted(() => ({
  fetchAiProviders: vi.fn(),
  createAiProvider: vi.fn(),
  updateAiProvider: vi.fn(),
  toggleAiProvider: vi.fn(),
  deleteAiProvider: vi.fn(),
  updateAiPreference: vi.fn(),
  testAiProvider: vi.fn(),
  fetchAssistantReferences: vi.fn(),
  fetchAssistantSessions: vi.fn(),
  fetchSessionMessages: vi.fn(),
  renameAssistantSession: vi.fn(),
  deleteAssistantSession: vi.fn(),
  uploadAssistantAttachment: vi.fn(),
  sseStart: vi.fn(),
  sseAbort: vi.fn(),
  msgSuccess: vi.fn(),
  msgWarning: vi.fn(),
  confirm: vi.fn(),
}))

vi.mock('@/api/aiConfig', () => ({
  fetchAiProviders: mocks.fetchAiProviders,
  createAiProvider: mocks.createAiProvider,
  updateAiProvider: mocks.updateAiProvider,
  toggleAiProvider: mocks.toggleAiProvider,
  deleteAiProvider: mocks.deleteAiProvider,
  updateAiPreference: mocks.updateAiPreference,
  testAiProvider: mocks.testAiProvider,
}))

vi.mock('@/api/assistant', () => ({
  assistantAskUrl: (id: number) => `/api/subjects/${id}/assistant/ask`,
  fetchAssistantReferences: mocks.fetchAssistantReferences,
  fetchAssistantSessions: mocks.fetchAssistantSessions,
  fetchSessionMessages: mocks.fetchSessionMessages,
  renameAssistantSession: mocks.renameAssistantSession,
  deleteAssistantSession: mocks.deleteAssistantSession,
  uploadAssistantAttachment: mocks.uploadAssistantAttachment,
}))

vi.mock('@/composables/useSseStream', async () => {
  const { ref } = await import('vue')
  return {
    useSseStream: () => ({
      streaming: ref(false),
      start: mocks.sseStart,
      abort: mocks.sseAbort,
    }),
  }
})

vi.mock('element-plus', () => ({
  ElMessage: {
    success: mocks.msgSuccess,
    warning: mocks.msgWarning,
  },
  ElMessageBox: {
    confirm: mocks.confirm,
  },
}))

const CONFIGURED_SNAPSHOT: UserAiConfigSnapshotVO = {
  providers: [
    {
      id: 1,
      name: 'DeepSeek',
      protocol: 'openai' as const,
      baseUrl: 'https://api.deepseek.com/v1',
      apiKeyHint: 'sk-••••••••4c81',
      models: ['deepseek-chat', 'deepseek-reasoner'],
      enabled: true,
      lastLatencyMs: 210,
      lastTestedAt: null,
      updatedAt: '2026-11-21T10:00:00',
    },
    {
      id: 2,
      name: 'Anthropic',
      protocol: 'anthropic' as const,
      baseUrl: 'https://api.anthropic.com',
      apiKeyHint: 'sk-••••••••71eb',
      models: ['claude-3-7-sonnet'],
      enabled: true,
      lastLatencyMs: null,
      lastTestedAt: null,
      updatedAt: '2026-11-21T10:00:00',
    },
  ],
  preference: {
    activeProviderId: 1,
    activeModel: 'deepseek-chat',
    reasoningEffort: 'high' as const,
  },
}

let wrapper: VueWrapper | null = null

async function mountAssistant(snapshot: UserAiConfigSnapshotVO = CONFIGURED_SNAPSHOT) {
  localStorage.setItem('ea_user', JSON.stringify({ id: 7, username: 'alice', role: 'ROLE_USER' }))
  localStorage.setItem('ea_access_token', 'test-token')
  mocks.fetchAiProviders.mockResolvedValue(structuredClone(snapshot))
  mocks.fetchAssistantReferences.mockResolvedValue({
    resources: [
      { id: 11, title: '第1章 操作系统概述', blockCount: 5 },
      { id: 12, title: '第2章 进程与线程', blockCount: 6 },
    ],
    questionSets: [
      { id: 21, title: '操作系统第1章练习题', questionCount: 20 },
    ],
  })
  mocks.fetchAssistantSessions.mockResolvedValue([
    { id: 101, title: 'TCP 拥塞控制讲解', createdAt: '2026-11-21T09:00:00', updatedAt: '2026-11-21T09:30:00' },
    { id: 102, title: 'OSPF 链路状态广播', createdAt: '2026-11-21T08:00:00', updatedAt: '2026-11-21T08:30:00' },
  ])
  mocks.fetchSessionMessages.mockResolvedValue([])

  const pinia = createPinia()
  setActivePinia(pinia)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/subjects/:subjectId/assistant', component: SubjectAssistantView },
    ],
  })
  await router.push('/subjects/1/assistant')
  await router.isReady()

  wrapper = mount(SubjectAssistantView, {
    attachTo: document.body,
    global: {
      plugins: [pinia, router],
      stubs: {
        MarkdownStream: { props: ['text'], template: '<div class="md-stub">{{ text }}</div>' },
      },
    },
  })
  await flushPromises()
}

beforeEach(() => {
  vi.clearAllMocks()
  Element.prototype.scrollTo = vi.fn()
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: vi.fn().mockImplementation((q: string) => ({
      matches: false,
      media: q,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    })),
  })
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  localStorage.clear()
  document.body.innerHTML = ''
})

describe('AI 助教 BYOK 与紧贴选择器', () => {
  it('预览端点拼装与后端一致，无多余模板', () => {
    expect(previewAiEndpoint('https://api.openai.com/v1', 'openai')).toBe('https://api.openai.com/v1/chat/completions')
    expect(previewAiEndpoint('https://api.deepseek.com', 'openai')).toBe('https://api.deepseek.com/v1/chat/completions')
    expect(previewAiEndpoint('https://api.anthropic.com', 'anthropic')).toBe('https://api.anthropic.com/v1/messages')
    expect(previewAiEndpoint('https://api.anthropic.com/v1/', 'anthropic')).toBe('https://api.anthropic.com/v1/messages')
  })

  it('未配置个人密钥时只在右上角与底栏触发器提示，不渲染多余警告横条并禁用发送', async () => {
    await mountAssistant({
      providers: [],
      preference: { activeProviderId: null, activeModel: null, reasoningEffort: 'high' },
    })
    expect(wrapper!.get('.top-config-trigger').text()).toContain('未配置模型 · 请先配置 API')
    expect(wrapper!.get('.unified-pill-trigger').text()).toContain('请先配置模型')
    expect((wrapper!.get('.composer-send-circle').element as HTMLButtonElement).disabled).toBe(true)
  })

  it('思考强度滑条无左上闪电图标、严格四档，且在模型列表选完模型后直接回到思考强度面板', async () => {
    mocks.updateAiPreference.mockImplementation(async (p) => p)
    await mountAssistant()

    await wrapper!.get('.unified-pill-trigger').trigger('click')
    const effortCard = wrapper!.get('.effort-card')
    expect(effortCard.findAll('.effort-scale-captions button').map((b) => b.text())).toEqual(['低', '中', '高', '极高'])
    // 不得有左上角闪电按钮，头部只有下钻模型按钮与重置按钮
    expect(effortCard.find('.effort-head-spacer').exists()).toBe(true)
    expect(effortCard.findAll('.effort-card-head button').length).toBe(2)

    await effortCard.get('.effort-model-drill').trigger('click')
    expect(wrapper!.find('.model-list-card').exists()).toBe(true)

    const options = wrapper!.findAll('.model-list-item')
    await options[1].trigger('click')
    await flushPromises()

    // 核心断言：选完模型后不关闭浮层，而是回到思考强度面板并携带新模型
    expect(wrapper!.find('.effort-card').exists()).toBe(true)
    expect(wrapper!.find('.model-list-card').exists()).toBe(false)
    expect(wrapper!.get('.effort-model-drill').text()).toContain('deepseek-reasoner')
    expect(mocks.updateAiPreference).toHaveBeenCalledWith({
      activeProviderId: 1,
      activeModel: 'deepseek-reasoner',
      reasoningEffort: 'high',
    })
  })

  it('发送提问携带选中的 providerId、model 与 reasoningEffort', async () => {
    mocks.updateAiPreference.mockImplementation(async (p) => p)
    await mountAssistant()

    await wrapper!.get('.unified-pill-trigger').trigger('click')
    await wrapper!.findAll('.effort-scale-captions button')[3].trigger('click')
    await flushPromises()

    await wrapper!.get('.composer-textarea').setValue('TCP 慢开始门限怎么变化？')
    await wrapper!.get('.composer-send-circle').trigger('click')

    expect(mocks.sseStart).toHaveBeenCalledTimes(1)
    const [url, payload] = mocks.sseStart.mock.calls[0]
    expect(url).toBe('/api/subjects/1/assistant/ask')
    expect(payload).toMatchObject({
      question: 'TCP 慢开始门限怎么变化？',
      providerId: 1,
      model: 'deepseek-chat',
      reasoningEffort: 'xhigh',
    })
  })

  it('会话搜索、点击「···」展开下拉菜单执行重命名、以及抽屉添加供应商均正常联动', async () => {
    mocks.createAiProvider.mockResolvedValue({
      ...CONFIGURED_SNAPSHOT,
      providers: [
        ...CONFIGURED_SNAPSHOT.providers,
        {
          id: 3,
          name: '自建网关',
          protocol: 'anthropic',
          baseUrl: 'https://relay.example.com',
          apiKeyHint: 'sk-••••••••1122',
          models: ['claude-3-7-sonnet-20250219'],
          enabled: true,
          lastLatencyMs: null,
          lastTestedAt: null,
          updatedAt: '2026-11-21T10:10:00',
        },
      ],
    })

    await mountAssistant()

    // 展开会话搜索并过滤会话
    await wrapper!.get('button[aria-label="搜索对话"]').trigger('click')
    await wrapper!.get('input[aria-label="搜索对话"]').setValue('OSPF')
    expect(wrapper!.findAll('.session-row')).toHaveLength(1)
    expect(wrapper!.get('.session-row').text()).toContain('OSPF')

    // 点击「···」弹出下拉菜单
    await wrapper!.get('.session-more-btn').trigger('click')
    const menu = document.body.querySelector('.session-dropdown-menu')
    expect(menu).not.toBeNull()
    expect(menu!.textContent).toContain('重命名')
    expect(menu!.textContent).toContain('删除对话')

    // 打开右侧抽屉并验证零模板与实时端点预览
    await wrapper!.get('.top-config-trigger').trigger('click')
    await flushPromises()
    const drawer = document.body.querySelector('.provider-drawer')!
    expect(drawer).not.toBeNull()
    expect(drawer.textContent).not.toContain('CC-Switch')
    expect(drawer.textContent).not.toContain('预设模板')

    const addBtn = Array.from(drawer.querySelectorAll('button')).find((b) => b.textContent?.includes('添加供应商'))!
    addBtn.click()
    await flushPromises()

    const nameInput = document.getElementById('byok-provider-name') as HTMLInputElement
    nameInput.value = '自建网关'
    nameInput.dispatchEvent(new Event('input'))

    const antRadio = Array.from(drawer.querySelectorAll('.proto-btn')).find((b) => b.textContent?.includes('Anthropic')) as HTMLButtonElement
    antRadio.click()
    await flushPromises()

    const urlInput = document.getElementById('byok-base-url') as HTMLInputElement
    urlInput.value = 'https://relay.example.com'
    urlInput.dispatchEvent(new Event('input'))
    await flushPromises()
    expect(drawer.querySelector('.endpoint-preview')!.textContent).toContain('POST https://relay.example.com/v1/messages')

    const keyInput = document.getElementById('byok-api-key') as HTMLInputElement
    keyInput.value = 'sk-ant-test-1122'
    keyInput.dispatchEvent(new Event('input'))

    const modelInput = document.getElementById('byok-new-model') as HTMLInputElement
    modelInput.value = 'claude-3-7-sonnet-20250219'
    modelInput.dispatchEvent(new Event('input'))
    modelInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flushPromises()

    const saveBtn = Array.from(drawer.querySelectorAll('button')).find((b) => b.textContent?.trim() === '保存配置') as HTMLButtonElement
    saveBtn.click()
    await flushPromises()

    expect(mocks.createAiProvider).toHaveBeenCalledWith({
      name: '自建网关',
      protocol: 'anthropic',
      baseUrl: 'https://relay.example.com',
      apiKey: 'sk-ant-test-1122',
      models: ['claude-3-7-sonnet-20250219'],
      enabled: true,
    })
  })

  it('全屏沉浸态默认展开常驻会话侧栏，可收起再展开且空态展示居中标题与三行快捷引导', async () => {
    await mountAssistant()

    const stage = wrapper!.get('.assistant-stage')
    expect(stage.classes()).toContain('is-sessions-open')
    expect(wrapper!.findAll('.session-row')).toHaveLength(2)

    expect(wrapper!.get('.chat-body').classes()).toContain('is-empty')
    expect(wrapper!.get('.empty-welcome-title').text()).toBe('随时可以开始。')
    expect(wrapper!.findAll('.starter-chip')).toHaveLength(3)

    // 点击会话栏头部收起按钮，会话栏收起并在顶栏出现展开按钮
    await wrapper!.get('button[aria-label="收起对话栏"]').trigger('click')
    expect(stage.classes()).not.toContain('is-sessions-open')

    await wrapper!.get('button[aria-label="展开对话栏"]').trigger('click')
    expect(stage.classes()).toContain('is-sessions-open')
  })

  it('输入多行或较长文本时自动切换为上方全宽输入、下方工具栏布局，清空或发送后恢复单行胶囊态', async () => {
    await mountAssistant()
    const box = wrapper!.get('.composer-box')
    const textarea = wrapper!.get('.composer-textarea')

    expect(box.classes()).not.toContain('is-expanded')

    // 输入多行内容 -> 立即切换为展开态（工具栏下移）
    await textarea.setValue('你根据讲义回答我下面的问题：\n操作系统的功能\n用户态和内核态\n多道批\n并发')
    await flushPromises()
    expect(box.classes()).toContain('is-expanded')

    // 清空后自动恢复单行紧凑胶囊态
    await textarea.setValue('')
    await flushPromises()
    expect(box.classes()).not.toContain('is-expanded')

    // 超出单行安全宽度的长单行同样自动展开，发送后恢复
    await textarea.setValue('这是一段明显超过单行胶囊输入区安全宽度的连续问题，需要自动将模型选择和添加附件按钮下移以留出完整宽度')
    await flushPromises()
    expect(box.classes()).toContain('is-expanded')

    await wrapper!.get('.composer-send-circle').trigger('click')
    await flushPromises()
    expect(box.classes()).not.toContain('is-expanded')
  })

  it('输入 @ 弹出讲义与题库分组下拉框，支持实时过滤、键盘选择、移除引用及发送限定范围；未引用时默认全量检索', async () => {
    await mountAssistant()
    const textarea = wrapper!.get('.composer-textarea')
    const inputEl = textarea.element as HTMLTextAreaElement

    // 普通邮箱中的 @ 不误触发下拉框
    await textarea.setValue('联系邮箱 user@example.com')
    inputEl.setSelectionRange(inputEl.value.length, inputEl.value.length)
    await textarea.trigger('input')
    await flushPromises()
    expect(wrapper!.find('.mention-popover').exists()).toBe(false)

    // 输入 @ 弹出分组下拉菜单（讲义 + 题库）
    await textarea.setValue('@')
    inputEl.setSelectionRange(1, 1)
    await textarea.trigger('input')
    await flushPromises()

    const popover = wrapper!.get('.mention-popover')
    expect(popover.text()).toContain('讲义')
    expect(popover.text()).toContain('第1章 操作系统概述')
    expect(popover.text()).toContain('第2章 进程与线程')
    expect(popover.text()).toContain('题库')
    expect(popover.text()).toContain('操作系统第1章练习题')

    // 实时过滤 + 键盘 ArrowDown + Enter 选中
    await textarea.setValue('@第1章')
    inputEl.setSelectionRange(4, 4)
    await textarea.trigger('input')
    await flushPromises()
    expect(wrapper!.findAll('.mention-item')).toHaveLength(2)

    await textarea.trigger('keydown', { key: 'ArrowDown' })
    await textarea.trigger('keydown', { key: 'Enter' })
    await flushPromises()

    // @第1章 被移除且已选引用芯片出现（操作系统第1章练习题），不会误发送提问
    expect(wrapper!.find('.mention-popover').exists()).toBe(false)
    expect(mocks.sseStart).not.toHaveBeenCalled()
    expect(inputEl.value).toBe('')
    expect(wrapper!.findAll('.composer-chip.is-reference')).toHaveLength(1)
    expect(wrapper!.get('.composer-chip.is-reference').text()).toContain('操作系统第1章练习题')

    // 再次输入 @ 点击选择一篇讲义，组合引用讲义 + 题库
    await textarea.setValue('帮我总结重点 @进程')
    inputEl.setSelectionRange(inputEl.value.length, inputEl.value.length)
    await textarea.trigger('input')
    await flushPromises()
    expect(wrapper!.findAll('.mention-item')).toHaveLength(1)
    await wrapper!.get('.mention-item').trigger('click')
    await flushPromises()

    expect(wrapper!.findAll('.composer-chip.is-reference')).toHaveLength(2)
    expect(inputEl.value).toBe('帮我总结重点 ')

    // 发送后请求体准确携带选中的 references，用户消息气泡也展示引用标签
    await wrapper!.get('.composer-send-circle').trigger('click')
    await flushPromises()

    expect(mocks.sseStart).toHaveBeenCalledTimes(1)
    const [, firstPayload] = mocks.sseStart.mock.calls[0]
    expect(firstPayload.question).toBe('帮我总结重点')
    expect(firstPayload.references).toEqual([
      { type: 'QUESTION_SET', id: 21 },
      { type: 'RESOURCE', id: 12 },
    ])
    expect(wrapper!.findAll('.user-file-pill.is-ref')).toHaveLength(2)

    // 发送完成后已选引用清空；不输入 @ 直接提问时 references 为空数组（后端默认引用全部讲义）
    expect(wrapper!.findAll('.composer-chip.is-reference')).toHaveLength(0)
    await textarea.setValue('什么是并发？')
    await wrapper!.get('.composer-send-circle').trigger('click')
    await flushPromises()
    expect(mocks.sseStart).toHaveBeenCalledTimes(2)
    expect(mocks.sseStart.mock.calls[1][1].references).toEqual([])
  })

  it('按 Escape 关闭 @ 引用下拉框且保留已输入的文本', async () => {
    await mountAssistant()
    const textarea = wrapper!.get('.composer-textarea')
    const inputEl = textarea.element as HTMLTextAreaElement

    await textarea.setValue('查询 @进程')
    inputEl.setSelectionRange(inputEl.value.length, inputEl.value.length)
    await textarea.trigger('input')
    await flushPromises()
    expect(wrapper!.find('.mention-popover').exists()).toBe(true)

    await textarea.trigger('keydown', { key: 'Escape' })
    await flushPromises()
    expect(wrapper!.find('.mention-popover').exists()).toBe(false)
    expect(inputEl.value).toBe('查询 @进程')
  })

  it('AI 思考期间实时分阶段展示进度与思考内容，完成后自动折叠可再展开，且首问 AI 生成标题即时同步至顶栏与会话栏', async () => {
    let capturedHandlers: {
      onEvent: (event: string, data: string) => void
      onFinish: () => void
    } | null = null
    mocks.sseStart.mockImplementation((_url: string, _body: unknown, handlers: any) => {
      capturedHandlers = handlers
    })

    await mountAssistant()
    await wrapper!.get('.composer-textarea').setValue('你根据当前六篇讲义总结用户态与内核态、多道批和进程通信')
    await wrapper!.get('.composer-send-circle').trigger('click')
    await flushPromises()

    expect(capturedHandlers).not.toBeNull()

    // 1. 阶段进度陆续到达（思考期间默认展开）
    capturedHandlers!.onEvent('stage', JSON.stringify({
      id: 'rewrite',
      status: 'running',
      label: '正在理解问题并提炼检索关键词…',
    }))
    capturedHandlers!.onEvent('stage', JSON.stringify({
      id: 'rewrite',
      status: 'done',
      label: '已完成问题理解与检索词提炼',
      detail: '检索词：用户态 内核态 多道批 进程通信',
    }))
    capturedHandlers!.onEvent('stage', JSON.stringify({
      id: 'retrieve',
      status: 'done',
      label: '已从本学科资料中命中 3 个相关片段',
      detail: '1. [讲义] 用户态与内核态\n2. [讲义] 进程通信方式',
    }))
    capturedHandlers!.onEvent('session', JSON.stringify({
      id: 301,
      title: '操作系统核心机制梳理',
      modelLabel: 'deepseek-chat · 高',
    }))
    capturedHandlers!.onEvent('stage', JSON.stringify({
      id: 'thinking',
      status: 'running',
      label: '模型深度思考中…',
    }))
    capturedHandlers!.onEvent('reasoning', '先对比特权级与切换开销，再梳理进程通信机制。')
    await flushPromises()

    // 首问 AI 生成的言简意赅标题立即呈现在顶栏与左侧会话列表中（无需等到回答结束）
    expect(wrapper!.get('.chat-conv-title').text()).toBe('操作系统核心机制梳理')
    expect(wrapper!.findAll('.session-row')[0].text()).toContain('操作系统核心机制梳理')

    // 思考进度面板处于展开态，展示各阶段状态与实时思考流
    const thinkingBlock = wrapper!.get('.thinking-block')
    expect(thinkingBlock.classes()).toContain('is-open')
    expect(thinkingBlock.text()).toContain('思考中')
    expect(thinkingBlock.text()).toContain('已完成问题理解与检索词提炼')
    expect(thinkingBlock.text()).toContain('已从本学科资料中命中 3 个相关片段')
    expect(wrapper!.get('.thinking-detail.is-reasoning').text()).toContain('先对比特权级与切换开销')

    // 点击已完成步骤可展开查看具体检索词详情
    await wrapper!.findAll('.thinking-step-row.is-clickable')[0].trigger('click')
    await flushPromises()
    expect(thinkingBlock.text()).toContain('检索词：用户态 内核态 多道批 进程通信')

    // 2. 收到正式回答并完成后，思考过程自动收拢为「已思考 Ns」，点击可再次展开
    capturedHandlers!.onEvent('stage', JSON.stringify({
      id: 'thinking',
      status: 'done',
      label: '已完成深度思考，正在输出回答',
    }))
    capturedHandlers!.onEvent('delta', '用户态运行普通程序，内核态执行特权指令。')
    capturedHandlers!.onFinish()
    await flushPromises()

    expect(wrapper!.get('.thinking-block').classes()).not.toContain('is-open')
    expect(wrapper!.get('.thinking-header').text()).toContain('已思考')

    await wrapper!.get('.thinking-header').trigger('click')
    await flushPromises()
    expect(wrapper!.get('.thinking-block').classes()).toContain('is-open')
  })
})
