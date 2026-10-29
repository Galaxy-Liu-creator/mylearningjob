import { computed, onScopeDispose, reactive, ref, shallowRef, watch } from 'vue'
import { defineStore } from 'pinia'
import { useUserStore } from '@/stores/user'
import { createCategory } from '@/api/question'
import * as api from '@/api/importUploads'
import type { ImportType } from '@/types/api'

export const activeUpload = (record: api.ImportUploadRecord) => ['UPLOADING','VERIFYING','QUEUED','RUNNING','UPLOADED','PARSING','AI_EXTRACTING'].includes(record.status)
const message = (cause: unknown) => cause instanceof Error ? cause.message : '请求失败，请稍后重试'

export const useImportUploadsStore = defineStore('importUploads', () => {
  const user = useUserStore()
  const tab = ref<'upload' | 'history'>('upload')
  const draft = reactive({ subjectId: undefined as number | undefined, categoryId: undefined as number | string | undefined, importType: 'QUESTION_BANK' as ImportType, fileName: '' })
  const selectedFile = shallowRef<File | null>(null)
  const starting = ref(false), error = ref(''), historyError = ref(''), historyLoading = ref(false)
  const records = ref<api.ImportUploadRecord[]>([]), total = ref(0)
  const params = reactive<api.UploadHistoryQuery>({ page: 1, size: 10, keyword: '', group: 'ALL', subjectId: undefined })
  const progress = reactive<Record<number, number>>({})
  const transferring = computed(() => Object.keys(progress).length)
  let actor = 0, generation = 0, timer: ReturnType<typeof setTimeout> | undefined
  let historyPromise: Promise<void> | null = null, historyQueued = false
  let requestId = '', fingerprint = ''
  const controllers = new Map<number, AbortController>()

  function schedule() {
    clearTimeout(timer)
    if (actor && (controllers.size || records.value.some(activeUpload))) {
      timer = setTimeout(() => { timer = undefined; void refreshHistory(true) }, 4000)
    }
  }
  function refreshHistory(quiet = false): Promise<void> {
    if (!actor) return Promise.resolve()
    if (historyPromise) { historyQueued = true; return historyPromise }
    const epoch = generation, query = { ...params }, key = JSON.stringify(query)
    if (!quiet) historyLoading.value = true
    historyPromise = api.getUploadHistory(query).then(result => {
      if (epoch !== generation) return
      if (key !== JSON.stringify(params)) { historyQueued = true; return }
      records.value = result.records; total.value = result.total; historyError.value = ''
    }).catch(cause => { if (epoch === generation) historyError.value = `上传历史读取失败：${message(cause)}` })
      .finally(() => {
        if (epoch !== generation) return
        historyPromise = null; historyLoading.value = false
        if (historyQueued) { historyQueued = false; void refreshHistory(true) } else schedule()
      })
    return historyPromise
  }
  function applyRecord(record: api.ImportUploadRecord) {
    const index = records.value.findIndex(item => item.id === record.id)
    if (index >= 0) records.value[index] = record
    else if (params.page === 1 && params.group === 'ALL' && !params.keyword && !params.subjectId) {
      records.value.unshift(record); records.value = records.value.slice(0, params.size); total.value++
    }
  }
  function selectFile(file: File | null) {
    if (starting.value) return
    selectedFile.value = file; draft.fileName = file?.name ?? ''; requestId = ''; fingerprint = ''; error.value = ''
  }
  async function transfer(record: api.ImportUploadRecord, file: File, epoch: number) {
    const controller = new AbortController(); controllers.set(record.id, controller); progress[record.id] = 0
    schedule()
    try {
      const updated = await api.sendImportUpload(record.id, file, {
        signal: controller.signal,
        onUploadProgress(event) { if (epoch === generation && event.total) progress[record.id] = Math.min(100, Math.round(event.loaded / event.total * 100)) },
      })
      if (epoch === generation) applyRecord(updated)
    } catch (cause) {
      if (epoch !== generation) return
      try { applyRecord(await api.reportInterruptedUpload(record.id)) }
      catch { historyError.value = `上传连接异常，正在核对服务端状态：${message(cause)}` }
    } finally {
      if (epoch === generation) { controllers.delete(record.id); delete progress[record.id]; void refreshHistory(true); schedule() }
    }
  }
  async function start() {
    if (starting.value || !actor || !selectedFile.value || !draft.subjectId) return false
    const epoch = generation, file = selectedFile.value, data = { ...draft }
    starting.value = true; error.value = ''
    try {
      let categoryId = typeof data.categoryId === 'number' ? data.categoryId : undefined
      if (typeof data.categoryId === 'string' && data.categoryId.trim()) {
        categoryId = (await createCategory(data.categoryId.trim())).id
        if (epoch !== generation) return false
        draft.categoryId = categoryId
      }
      const nextFingerprint = JSON.stringify([file.name, file.size, data.importType, data.subjectId, categoryId])
      if (fingerprint !== nextFingerprint) { fingerprint = nextFingerprint; requestId = crypto.randomUUID() }
      const record = await api.startImportUpload({ requestId, fileName: file.name, sizeBytes: file.size, importType: data.importType, subjectId: data.subjectId!, categoryId })
      if (epoch !== generation) return false
      Object.assign(params, { page: 1, keyword: '', subjectId: undefined, group: 'ALL' })
      tab.value = 'history'; applyRecord(record)
      if (selectedFile.value === file) { selectedFile.value = null; draft.fileName = '' }
      if (!record.taskId && record.phase === 'UPLOADING') void transfer(record, file, epoch)
      else void refreshHistory(true)
      return true
    } catch (cause) {
      if (epoch === generation) error.value = `上传记录创建失败，文件尚未发送：${message(cause)}`
      return false
    } finally { if (epoch === generation) starting.value = false }
  }
  function reset() {
    if (starting.value) return
    selectFile(null); Object.assign(draft, { subjectId: undefined, categoryId: undefined, importType: 'QUESTION_BANK' })
  }
  function prepareRetry(record: api.ImportUploadRecord) {
    if (starting.value) return
    selectFile(null); Object.assign(draft, { subjectId: record.subjectId ?? undefined, categoryId: record.categoryId ?? undefined, importType: record.importType }); tab.value = 'upload'
  }
  function clearClient() {
    generation++; clearTimeout(timer); timer = undefined; controllers.forEach(controller => controller.abort()); controllers.clear()
    Object.keys(progress).forEach(id => delete progress[Number(id)])
    starting.value = false; error.value = ''; historyError.value = ''; records.value = []; total.value = 0; historyLoading.value = false
    historyPromise = null; historyQueued = false; tab.value = 'upload'
    Object.assign(params, { page: 1, size: 10, keyword: '', group: 'ALL', subjectId: undefined }); reset()
  }
  watch(() => user.userInfo?.id, id => {
    const next = id ?? 0
    if (next === actor) return
    clearClient(); actor = next
    if (actor) void refreshHistory()
  }, { immediate: true })
  onScopeDispose(clearClient)
  return { tab, draft, selectedFile, starting, error, historyError, historyLoading, records, total, params, progress, transferring, selectFile, start, reset, prepareRetry, refreshHistory }
})
