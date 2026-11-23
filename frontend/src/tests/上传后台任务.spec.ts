import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, disposePinia, setActivePinia } from 'pinia'
import { defineComponent, h, reactive } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { useImportUploadsStore } from '@/stores/importUploads'
import * as api from '@/api/importUploads'
import type { ImportUploadRecord } from '@/api/importUploads'

const actor = vi.hoisted(() => ({ value: null as unknown as { userInfo: { id: number } | null } }))
vi.mock('@/stores/user', () => ({ useUserStore: () => actor.value }))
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
let pinia: ReturnType<typeof createPinia>
const record = (overrides = {}): ImportUploadRecord => ({ id: 1, requestId: 'sample', fileName: '资料.pdf', sizeBytes: 4, importType: 'QUESTION_BANK', subjectId: 3, subjectName: '计算机网络', categoryId: null, status: 'UPLOADING', phase: 'UPLOADING', taskId: null, canPreview: false, errorMessage: null, failureStage: null, createdAt: '2026-10-29T09:00:00', updatedAt: '2026-10-29T09:00:00', ...overrides })
const page = (records: ImportUploadRecord[] = []) => ({ records, total: records.length, page: 1, size: 10 })
function file(store: ReturnType<typeof useImportUploadsStore>) { store.draft.subjectId = 3; store.selectFile(new File(['data'], '资料.pdf', { type: 'application/pdf' })) }
beforeEach(() => {
  vi.useFakeTimers(); pinia = createPinia(); setActivePinia(pinia); actor.value = reactive({ userInfo: { id: 1 } })
  vi.mocked(api.getUploadHistory).mockResolvedValue(page())
  vi.mocked(api.startImportUpload).mockResolvedValue(record())
  vi.mocked(api.sendImportUpload).mockResolvedValue(record({ status: 'QUEUED', phase: 'QUEUED', taskId: 21 }))
})
afterEach(() => { disposePinia(pinia); vi.clearAllMocks(); vi.useRealTimers() })

describe('上传跨页面与历史恢复', () => {
  it('卸载上传页面后继续传输，再次访问仍使用同一任务状态', async () => {
    const view = mount(defineComponent({ setup() { useImportUploadsStore(); return () => h('div') } }), { global: { plugins: [pinia] } })
    const store = useImportUploadsStore(); await flushPromises(); file(store)
    let finish!: (value: ImportUploadRecord) => void
    vi.mocked(api.sendImportUpload).mockReturnValueOnce(new Promise(resolve => { finish = resolve }))
    await store.start(); view.unmount()
    expect(vi.mocked(api.sendImportUpload).mock.calls[0][2]?.signal?.aborted).toBe(false)
    expect(useImportUploadsStore().tab).toBe('history')
    expect(store.progress[1]).toBe(0)
    vi.mocked(api.getUploadHistory).mockResolvedValue(page([record({ phase: 'QUEUED', status: 'QUEUED', taskId: 21 })]))
    finish(record({ phase: 'QUEUED', status: 'QUEUED', taskId: 21 })); await flushPromises()
    expect(store.records[0].status).toBe('QUEUED')
  })
  it('未提交的文件与分类在切换页面后保留', async () => {
    const first = useImportUploadsStore(); await flushPromises(); file(first); first.draft.categoryId = 11
    const next = useImportUploadsStore()
    expect(next.selectedFile?.name).toBe('资料.pdf'); expect(next.draft.subjectId).toBe(3); expect(next.draft.categoryId).toBe(11)
  })
  it('从服务端恢复历史和处理中状态，完成后停止轮询', async () => {
    vi.mocked(api.getUploadHistory).mockResolvedValueOnce(page([record({ phase: 'RUNNING', status: 'AI_EXTRACTING', taskId: 21 })]))
    const store = useImportUploadsStore(); await flushPromises()
    expect(store.records[0].status).toBe('AI_EXTRACTING')
    vi.mocked(api.getUploadHistory).mockResolvedValue(page([record({ phase: 'DONE', status: 'REVIEWING', taskId: 21, canPreview: true })]))
    await vi.advanceTimersByTimeAsync(4000)
    expect(store.records[0].canPreview).toBe(true)
    const calls = vi.mocked(api.getUploadHistory).mock.calls.length
    await vi.advanceTimersByTimeAsync(12000)
    expect(api.getUploadHistory).toHaveBeenCalledTimes(calls)
  })
  it('上传失败保留服务端失败原因，重新上传保留旧历史', async () => {
    const store = useImportUploadsStore(); await flushPromises(); file(store)
    const failed = record({ status: 'FAILED', phase: 'FAILED', failureStage: 'UPLOAD', errorMessage: '文件内容与类型不匹配' })
    vi.mocked(api.sendImportUpload).mockRejectedValueOnce(new Error('上传失败'))
    vi.mocked(api.reportInterruptedUpload).mockResolvedValue(failed)
    vi.mocked(api.getUploadHistory).mockResolvedValue(page([failed]))
    await store.start(); await flushPromises()
    expect(store.records[0].errorMessage).toBe('文件内容与类型不匹配')
    store.prepareRetry(failed)
    expect(store.tab).toBe('upload'); expect(store.selectedFile).toBeNull(); expect(store.records[0].status).toBe('FAILED')
  })
  it('重新登录后旧账号的迟到响应不会进入新账号历史', async () => {
    let finish!: (value: ReturnType<typeof page>) => void
    vi.mocked(api.getUploadHistory).mockReturnValueOnce(new Promise(resolve => { finish = resolve }))
    const store = useImportUploadsStore()
    actor.value.userInfo = { id: 2 }; await flushPromises()
    finish(page([record()])); await flushPromises()
    expect(store.records).toEqual([])
  })
  it('创建记录期间防止重复提交', async () => {
    const store = useImportUploadsStore(); await flushPromises(); file(store)
    let finish!: (value: ImportUploadRecord) => void
    vi.mocked(api.startImportUpload).mockReturnValueOnce(new Promise(resolve => { finish = resolve }))
    const pending = store.start()
    expect(await store.start()).toBe(false); expect(api.startImportUpload).toHaveBeenCalledTimes(1)
    finish(record()); await pending; await flushPromises()
  })
  it('读取历史失败明确呈现，下一次成功后恢复', async () => {
    vi.mocked(api.getUploadHistory).mockRejectedValueOnce(new Error('连接中断'))
    const store = useImportUploadsStore(); await flushPromises()
    expect(store.historyError).toContain('连接中断')
    await store.refreshHistory()
    expect(store.historyError).toBe('')
  })
  it('退出登录会清除草稿并终止当前浏览器传输', async () => {
    const store = useImportUploadsStore(); await flushPromises(); file(store)
    vi.mocked(api.sendImportUpload).mockReturnValueOnce(new Promise(() => {}))
    await store.start()
    const signal = vi.mocked(api.sendImportUpload).mock.calls[0][2]?.signal
    actor.value.userInfo = null; await flushPromises()
    expect(signal?.aborted).toBe(true); expect(store.records).toEqual([]); expect(store.selectedFile).toBeNull()
  })
  it('输入新学科和新分类时直接通过 newSubjectName/newCategoryName 提交，不再预调分类创建接口', async () => {
    const store = useImportUploadsStore(); await flushPromises()
    store.draft.subjectId = '  操作系统  '
    store.draft.categoryId = ' 进程调度 '
    store.selectFile(new File(['data'], 'os.pdf', { type: 'application/pdf' }))
    vi.mocked(api.startImportUpload).mockResolvedValueOnce(record({ subjectId: null, subjectName: '操作系统', requestedCategoryName: '进程调度', subjectReviewStatus: 'PENDING' }))
    const ok = await store.start(); await flushPromises()
    expect(ok).toBe(true)
    expect(api.startImportUpload).toHaveBeenCalledWith(expect.objectContaining({
      fileName: 'os.pdf',
      newSubjectName: '操作系统',
      newCategoryName: '进程调度',
    }))
    const payload = vi.mocked(api.startImportUpload).mock.calls[0][0]
    expect(payload.subjectId).toBeUndefined()
    expect(payload.categoryId).toBeUndefined()
  })
  it('新学科搭配已有分类 ID 时显式报错，不静默丢弃', async () => {
    const store = useImportUploadsStore(); await flushPromises()
    store.draft.subjectId = '操作系统'
    store.draft.categoryId = 99
    store.selectFile(new File(['data'], 'os.pdf', { type: 'application/pdf' }))
    const ok = await store.start()
    expect(ok).toBe(false)
    expect(store.error).toContain('新学科不能关联已有分类')
    expect(api.startImportUpload).not.toHaveBeenCalled()
  })
  it('失败记录重试时恢复新学科名称与新分类名称', async () => {
    const store = useImportUploadsStore(); await flushPromises()
    store.prepareRetry(record({
      status: 'FAILED',
      phase: 'FAILED',
      subjectId: null,
      subjectName: '操作系统',
      categoryId: null,
      requestedCategoryName: '内存管理',
    }))
    expect(store.draft.subjectId).toBe('操作系统')
    expect(store.draft.categoryId).toBe('内存管理')
  })
  it('失败记录原地重试直接停留在上传历史并显示进度，不跳回上传资料页', async () => {
    const store = useImportUploadsStore(); await flushPromises(); file(store)
    const failed = record({ id: 1, status: 'FAILED', phase: 'FAILED', failureStage: 'UPLOAD', errorMessage: '网络超时' })
    vi.mocked(api.sendImportUpload).mockRejectedValueOnce(new Error('网络超时'))
    vi.mocked(api.reportInterruptedUpload).mockResolvedValueOnce(failed)
    vi.mocked(api.getUploadHistory).mockResolvedValue(page([failed]))
    await store.start(); await flushPromises()
    expect(store.tab).toBe('history')
    expect(store.canRetryWithoutFile(failed)).toBe(true)

    let finishRetry!: (value: ImportUploadRecord) => void
    vi.mocked(api.retryImportUpload).mockResolvedValueOnce(record({ id: 1, status: 'UPLOADING', phase: 'UPLOADING', errorMessage: null, failureStage: null }))
    vi.mocked(api.sendImportUpload).mockReturnValueOnce(new Promise(resolve => { finishRetry = resolve }))

    const ok = await store.retryInPlace(failed)
    expect(ok).toBe(true)
    expect(store.tab).toBe('history')
    expect(store.records[0].status).toBe('UPLOADING')
    expect(store.progress[1]).toBe(0)

    vi.mocked(api.getUploadHistory).mockResolvedValue(page([record({ id: 1, status: 'QUEUED', phase: 'QUEUED', taskId: 33 })]))
    finishRetry(record({ id: 1, status: 'QUEUED', phase: 'QUEUED', taskId: 33 }))
    await flushPromises()
    expect(store.records[0].status).toBe('QUEUED')
  })
  it('删除上传记录会立即从历史移除并更新总数', async () => {
    const item = record({ id: 8, status: 'PUBLISHED', phase: 'DONE', taskId: 21, canPreview: true })
    vi.mocked(api.getUploadHistory).mockResolvedValueOnce(page([item]))
    vi.mocked(api.deleteImportUpload).mockResolvedValueOnce(null)
    const store = useImportUploadsStore(); await flushPromises()
    expect(store.records).toHaveLength(1)
    const ok = await store.removeRecord(item)
    expect(ok).toBe(true)
    expect(api.deleteImportUpload).toHaveBeenCalledWith(8)
    expect(store.records).toEqual([])
    expect(store.total).toBe(0)
  })
})
