import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, disposePinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ImportUploadView from '@/views/import/ImportUploadView.vue'
import ImportPreviewView from '@/views/import/ImportPreviewView.vue'
import AdminImportReviewsView from '@/views/admin/AdminImportReviewsView.vue'
import * as importUploadsApi from '@/api/importUploads'
import * as importApi from '@/api/import'
import * as subjectApi from '@/api/subject'
import * as questionApi from '@/api/question'
import { useUserStore } from '@/stores/user'

vi.mock('vue-router', () => ({
  RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' },
  useRoute: () => ({ params: { taskId: '77' }, query: {} }),
  useRouter: () => ({ push: vi.fn() }),
}))

vi.mock('@/api/importUploads', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/importUploads')>()
  return {
    ...actual,
    startImportUpload: vi.fn(),
    sendImportUpload: vi.fn(),
    reportInterruptedUpload: vi.fn(),
    retryImportUpload: vi.fn(),
    deleteImportUpload: vi.fn(),
    getUploadHistory: vi.fn(),
  }
})

vi.mock('@/api/import', () => ({
  getTaskPreview: vi.fn(),
  publishTask: vi.fn(),
  updateTaskPreview: vi.fn(),
  approveImportReview: vi.fn(),
  rejectImportReview: vi.fn(),
  resubmitImportTask: vi.fn(),
  getAdminImportReviews: vi.fn(),
}))

vi.mock('@/api/subject', () => ({
  getSubjects: vi.fn(),
}))

vi.mock('@/api/question', () => ({
  getCategories: vi.fn(),
}))

vi.mock('element-plus', async (importOriginal) => {
  const actual = await importOriginal<typeof import('element-plus')>()
  return {
    ...actual,
    ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
    ElMessageBox: { confirm: vi.fn().mockResolvedValue(undefined) },
  }
})

const subjectsFixture = [
  {
    id: 1, name: '计算机网络原理', sort: 0, status: 1,
    questionCount: 10, questionSetCount: 1, resourceCount: 1,
    createdAt: '2026-11-01 00:00:00', updatedAt: '2026-11-01 00:00:00',
  },
  {
    id: 2, name: '已停用课程', sort: 1, status: 0,
    questionCount: 0, questionSetCount: 0, resourceCount: 0,
    createdAt: '2026-11-01 00:00:00', updatedAt: '2026-11-01 00:00:00',
  },
]

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  const userStore = useUserStore()
  userStore.userInfo = {
    id: 1, username: 'admin', nickname: '系统管理员', role: 'ROLE_ADMIN',
    email: null, avatar: null, phone: null, emailVerified: false, phoneVerified: false, bio: null,
    mustChangePassword: false, createdAt: '2026-11-01 00:00:00',
  }
  vi.mocked(subjectApi.getSubjects).mockResolvedValue(subjectsFixture)
  vi.mocked(questionApi.getCategories).mockResolvedValue([
    { id: 10, name: '计算机网络原理', parentId: null, sort: 0, questionCount: 10, children: [{ id: 11, name: '第1章 概述', parentId: 10, sort: 1, questionCount: 5, children: [] }] },
  ])
  vi.mocked(importUploadsApi.getUploadHistory).mockResolvedValue({ records: [], total: 0, page: 1, size: 10 })
})

afterEach(() => {
  disposePinia(pinia)
  vi.clearAllMocks()
})

describe('资料入库、预览审核与管理端导入审核对齐', () => {
  it('上传页输入新学科「操作系统」后提交 newSubjectName，并按选定学科联动加载分类', async () => {
    vi.mocked(importUploadsApi.startImportUpload).mockResolvedValue({
      id: 9, requestId: 'req-1', fileName: 'os.pdf', sizeBytes: 128,
      importType: 'LEARNING_RESOURCE', subjectId: 5, subjectName: '操作系统',
      categoryId: null, status: 'UPLOADING', phase: 'UPLOADING', taskId: null,
      canPreview: false, errorMessage: null, failureStage: null,
      createdAt: '2026-11-22 10:00:00', updatedAt: '2026-11-22 10:00:00',
      requestedCategoryName: '进程管理',
    })
    vi.mocked(importUploadsApi.sendImportUpload).mockResolvedValue({
      id: 9, requestId: 'req-1', fileName: 'os.pdf', sizeBytes: 128,
      importType: 'LEARNING_RESOURCE', subjectId: 5, subjectName: '操作系统',
      categoryId: null, status: 'QUEUED', phase: 'QUEUED', taskId: 88,
      canPreview: false, errorMessage: null, failureStage: null,
      createdAt: '2026-11-22 10:00:00', updatedAt: '2026-11-22 10:00:00',
      requestedCategoryName: '进程管理',
    })

    const wrapper = mount(ImportUploadView, { attachTo: document.body, global: { plugins: [pinia, ElementPlus] } })
    await flushPromises()

    // 初始未选学科，不拉取全量未过滤分类
    expect(questionApi.getCategories).not.toHaveBeenCalled()

    // 所属学科为可编辑文本输入框 + 下拉框：展开下拉选中已有学科 -> 触发带 subjectId 的分类查询
    const subjectInput = wrapper.get('input[aria-label="所属学科"]')
    await subjectInput.trigger('focus')
    await flushPromises()
    const existingSubjectOpt = wrapper.findAll('[role="option"]').find(o => o.text().includes('计算机网络原理'))
    expect(existingSubjectOpt).toBeTruthy()
    await existingSubjectOpt!.trigger('click')
    await flushPromises()
    expect((subjectInput.element as HTMLInputElement).value).toBe('计算机网络原理')
    expect(questionApi.getCategories).toHaveBeenCalledWith(1)

    // 下拉选择已有分类后，输入框内保留可原位修改的真实文本（无需清空重写）
    const categoryInput = wrapper.get('input[aria-label="资料分类"]')
    await categoryInput.trigger('focus')
    await flushPromises()
    const chapterOpt = wrapper.findAll('[role="option"]').find(o => o.text().includes('第1章 概述'))
    expect(chapterOpt).toBeTruthy()
    await chapterOpt!.trigger('click')
    await flushPromises()
    expect((categoryInput.element as HTMLInputElement).value).toBe('第1章 概述')

    // 直接在原学科文本上修改为新学科「操作系统」 -> 清空旧学科 ID 分类并展示管理员创建提示
    await subjectInput.setValue('操作系统')
    await flushPromises()
    expect((subjectInput.element as HTMLInputElement).value).toBe('操作系统')
    expect(wrapper.text()).toContain('将自动创建新学科「操作系统」')

    // 直接在分类输入框编辑为新分类名称并选择文件后提交
    await categoryInput.setValue('进程管理')
    const fileInput = wrapper.find('input[type="file"]')
    const pdf = new File(['hello'], 'os.pdf', { type: 'application/pdf' })
    Object.defineProperty(fileInput.element, 'files', { value: [pdf], configurable: true })
    await fileInput.trigger('change')
    await flushPromises()

    const submitBtn = wrapper.findAll('button').find(b => b.text().includes('开始智能入库'))
    await submitBtn!.trigger('click')
    await flushPromises()

    expect(importUploadsApi.startImportUpload).toHaveBeenCalledWith(expect.objectContaining({
      fileName: 'os.pdf',
      newSubjectName: '操作系统',
      newCategoryName: '进程管理',
    }))
    wrapper.unmount()
  })

  it('预览页对管理员待审新学科提供通过并发布和驳回入口，并携带 version 提交', async () => {
    vi.mocked(importApi.getTaskPreview).mockResolvedValue({
      id: 77, ownerUserId: 2, fileName: 'os-notes.pdf', importType: 'LEARNING_RESOURCE',
      subjectId: null, subjectApplicationId: 12, subjectName: '操作系统',
      subjectReviewStatus: 'PENDING', requestedCategoryName: '文件系统',
      status: 'REVIEWING', version: 3, canEdit: true, canPublish: false,
      legacyFrozen: false, canResubmit: false,
      createdAt: '2026-11-22 10:00:00', updatedAt: '2026-11-22 10:00:00',
      aiResult: JSON.stringify({ subject: '操作系统', title: '操作系统讲义', blocks: [{ title: '进程', summary: '简介', key_points: ['PCB'], examples: [], page_range: '1-2' }] }),
    })
    vi.mocked(importApi.approveImportReview).mockResolvedValue({
      taskId: 77, ownerUserId: 2, fileName: 'os-notes.pdf', importType: 'LEARNING_RESOURCE',
      subjectId: 6, subjectName: '操作系统', subjectApplicationId: 12, subjectReviewStatus: 'APPROVED',
      categoryId: 22, requestedCategoryName: '文件系统', status: 'PUBLISHED',
      reviewReason: null, version: 4, createdAt: '2026-11-22 10:00:00',
    })

    const wrapper = mount(ImportPreviewView, { attachTo: document.body, global: { plugins: [pinia, ElementPlus] } })
    await flushPromises()

    expect(wrapper.text()).toContain('操作系统')
    expect(wrapper.text()).toContain('待审学科')
    expect(wrapper.text()).toContain('新分类：文件系统')

    const approveBtn = wrapper.findAll('button').find(b => b.text().trim() === '通过并发布')
    expect(approveBtn).toBeTruthy()
    await approveBtn!.trigger('click')
    await flushPromises()

    const confirmBtn = [...document.querySelectorAll('button')].find(b => b.textContent?.includes('确认通过并发布'))
    expect(confirmBtn).toBeTruthy()
    confirmBtn!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()

    expect(importApi.approveImportReview).toHaveBeenCalledWith(77, { version: 3 })
    wrapper.unmount()
  })

  it('预览页对已驳回任务的原上传者展示驳回原因并支持重提', async () => {
    const userStore = useUserStore()
    userStore.userInfo = { ...userStore.userInfo!, id: 2, role: 'ROLE_USER' }
    vi.mocked(importApi.getTaskPreview).mockResolvedValue({
      id: 77, ownerUserId: 2, fileName: 'os-notes.pdf', importType: 'LEARNING_RESOURCE',
      subjectId: null, subjectApplicationId: 12, subjectName: '操作系统',
      subjectReviewStatus: 'REJECTED', requestedCategoryName: '文件系统',
      status: 'REJECTED', reviewReason: '请规范学科名称', version: 4,
      canEdit: true, canPublish: false, legacyFrozen: false, canResubmit: true,
      createdAt: '2026-11-22 10:00:00', updatedAt: '2026-11-22 10:00:00',
      aiResult: JSON.stringify({ subject: '操作系统', title: '操作系统讲义', blocks: [{ title: '进程', summary: '简介', key_points: ['PCB'], examples: [], page_range: '1-2' }] }),
    })
    vi.mocked(importApi.resubmitImportTask).mockResolvedValue({
      taskId: 77, ownerUserId: 2, fileName: 'os-notes.pdf', importType: 'LEARNING_RESOURCE',
      subjectId: null, subjectName: '操作系统', subjectApplicationId: 13, subjectReviewStatus: 'PENDING',
      categoryId: null, requestedCategoryName: '文件系统', status: 'REVIEWING',
      reviewReason: null, version: 5, createdAt: '2026-11-22 10:00:00',
    })

    const wrapper = mount(ImportPreviewView, { attachTo: document.body, global: { plugins: [pinia, ElementPlus] } })
    await flushPromises()

    expect(wrapper.find('[role="alert"]').text()).toContain('请规范学科名称')
    const resubmitBtn = wrapper.findAll('button').find(b => b.text().includes('调整归属并重新提交'))
    expect(resubmitBtn).toBeTruthy()
    await resubmitBtn!.trigger('click')
    await flushPromises()

    const confirmBtn = [...document.querySelectorAll('button')].find(b => b.textContent?.trim() === '提交审核')
    expect(confirmBtn).toBeTruthy()
    confirmBtn!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()

    expect(importApi.resubmitImportTask).toHaveBeenCalledWith(77, {
      version: 4,
      newSubjectName: '操作系统',
      newCategoryName: '文件系统',
    })
    wrapper.unmount()
  })

  it('管理端导入审核页加载待审列表并支持批准与驳回', async () => {
    vi.mocked(importApi.getAdminImportReviews).mockResolvedValue({
      records: [{
        taskId: 88, ownerUserId: 2, fileName: 'os-bank.pdf', importType: 'QUESTION_BANK',
        subjectId: null, subjectName: '操作系统', subjectApplicationId: 15, subjectReviewStatus: 'PENDING',
        categoryId: null, requestedCategoryName: '内存管理', status: 'REVIEWING',
        reviewReason: null, version: 2, createdAt: '2026-11-22 10:30:00',
      }],
      total: 1, page: 1, size: 10,
    })
    vi.mocked(importApi.rejectImportReview).mockResolvedValue({
      taskId: 88, ownerUserId: 2, fileName: 'os-bank.pdf', importType: 'QUESTION_BANK',
      subjectId: null, subjectName: '操作系统', subjectApplicationId: 15, subjectReviewStatus: 'REJECTED',
      categoryId: null, requestedCategoryName: '内存管理', status: 'REJECTED',
      reviewReason: '题目不完整', version: 3, createdAt: '2026-11-22 10:30:00',
    })

    const wrapper = mount(AdminImportReviewsView, { attachTo: document.body, global: { plugins: [pinia, ElementPlus] } })
    await flushPromises()

    expect(importApi.getAdminImportReviews).toHaveBeenCalledWith(expect.objectContaining({ status: 'REVIEWING' }))
    expect(wrapper.text()).toContain('os-bank.pdf')
    expect(wrapper.text()).toContain('新学科申请')
    expect(wrapper.text()).toContain('新分类：内存管理')

    const rejectBtn = wrapper.findAll('button').find(b => b.text().trim() === '驳回')
    expect(rejectBtn).toBeTruthy()
    await rejectBtn!.trigger('click')
    await flushPromises()

    const textarea = document.querySelector('textarea') as HTMLTextAreaElement
    textarea.value = '题目不完整'
    textarea.dispatchEvent(new Event('input', { bubbles: true }))
    await flushPromises()

    const confirmReject = [...document.querySelectorAll('button')].find(b => b.textContent?.includes('确认驳回'))
    confirmReject!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()

    expect(importApi.rejectImportReview).toHaveBeenCalledWith(88, { version: 2, reason: '题目不完整' })
    wrapper.unmount()
  })

  it('上传历史页支持失败记录原地重试显示进度，且所有记录均有删除按钮', async () => {
    const failedRow: importUploadsApi.ImportUploadRecord = {
      id: 3, requestId: 'req-3', fileName: 'os.pptx', sizeBytes: 2048,
      importType: 'QUESTION_BANK', subjectId: 5, subjectName: '操作系统',
      categoryId: null, status: 'FAILED', phase: 'FAILED', taskId: 40,
      canPreview: false, errorMessage: '文档解析失败', failureStage: 'PARSE',
      createdAt: '2026-11-22 22:00:00', updatedAt: '2026-11-22 22:00:05',
      requestedCategoryName: '第一章',
    }
    const publishedRow: importUploadsApi.ImportUploadRecord = {
      id: 1, requestId: 'legacy-1', fileName: 'net.pdf', sizeBytes: 1024,
      importType: 'QUESTION_BANK', subjectId: 1, subjectName: '计算机网络原理',
      categoryId: 1, status: 'PUBLISHED', phase: 'LEGACY', taskId: 1,
      canPreview: true, errorMessage: null, failureStage: null,
      createdAt: '2026-10-28 22:19:00', updatedAt: '2026-10-28 22:19:00',
    }
    vi.mocked(importUploadsApi.getUploadHistory).mockResolvedValue({
      records: [failedRow, publishedRow], total: 2, page: 1, size: 10,
    })
    vi.mocked(importUploadsApi.retryImportUpload).mockResolvedValue({
      ...failedRow, status: 'QUEUED', phase: 'QUEUED', errorMessage: null, failureStage: null,
    })
    vi.mocked(importUploadsApi.deleteImportUpload).mockResolvedValue(null)

    const wrapper = mount(ImportUploadView, { attachTo: document.body, global: { plugins: [pinia, ElementPlus] } })
    await flushPromises()

    // 切到上传历史页
    const historyTab = wrapper.findAll('button').find(b => b.text().trim() === '上传历史')
    await historyTab!.trigger('click')
    await flushPromises()

    // 所有记录（失败 + 已发布）都有删除按钮
    const deleteButtons = wrapper.findAll('.history-delete-btn')
    expect(deleteButtons).toHaveLength(2)

    // 点击失败行「重新上传」后停留在上传历史，原地切换为等待处理并显示进度条
    const retryBtn = wrapper.findAll('.history-actions button').find(b => b.text().trim() === '重新上传')
    expect(retryBtn).toBeTruthy()
    await retryBtn!.trigger('click')
    await flushPromises()
    expect(importUploadsApi.retryImportUpload).toHaveBeenCalledWith(3)
    expect(wrapper.find('.history-panel').exists()).toBe(true)
    expect(wrapper.text()).toContain('等待处理')

    // 点击第二条（已发布记录）删除按钮确认后调用 DELETE 接口
    await deleteButtons[1].trigger('click')
    await flushPromises()
    expect(importUploadsApi.deleteImportUpload).toHaveBeenCalledWith(1)
    expect(wrapper.findAll('.history-table tbody tr')).toHaveLength(1)
    wrapper.unmount()
  })
})
