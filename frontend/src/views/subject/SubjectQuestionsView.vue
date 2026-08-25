<template>
  <div class="subject-questions-view">
    <div class="view-header">
      <div class="header-titles">
        <h2 class="view-title">题库</h2>
        <p class="view-desc">每份上传的资料是一套题，选择一套开始练习或查看答案</p>
      </div>
      <div class="header-aside">
        <dl v-if="subjectInfo" class="subject-stats">
          <div class="stat">
            <dt class="stat-label">题目数</dt>
            <dd class="stat-value">{{ subjectInfo.questionCount }}</dd>
          </div>
          <div class="stat">
            <dt class="stat-label">套题数</dt>
            <dd class="stat-value">{{ sets.length }}</dd>
          </div>
        </dl>
        <el-button type="primary" @click="handleUpload">上传题库</el-button>
      </div>
    </div>

    <div v-if="loading" class="set-grid">
      <el-skeleton v-for="i in 3" :key="i" animated class="set-skeleton">
        <template #template>
          <el-skeleton-item variant="text" style="width: 60%" />
          <el-skeleton-item variant="text" style="width: 40%; margin-top: 12px" />
        </template>
      </el-skeleton>
    </div>

    <ul v-else-if="sets.length" class="set-grid">
      <li v-for="set in sets" :key="set.taskId" class="set-card">
        <div class="set-card-body">
          <div class="set-icon" aria-hidden="true"><FileText :size="22" :stroke-width="1.75" /></div>
          <h3 class="set-name" :title="set.name">{{ set.name }}</h3>
          <p class="set-meta">
            <span class="set-count">{{ set.questionCount }} 题</span>
            <span class="set-date">{{ formatDate(set.createdAt) }}</span>
          </p>
        </div>
        <div class="set-card-actions">
          <el-button type="primary" :loading="startingId === set.taskId" @click="beginPractice(set)">完整练习</el-button>
          <el-button @click="openSetRandom(set)">随机练习</el-button>
          <el-button text :loading="reviewingId === set.taskId" @click="browse(set)">查看答案</el-button>
        </div>
      </li>
    </ul>

    <el-empty v-else description="该学科暂无套题" :image-size="120">
      <template #description>
        <p class="empty-text">上传习题文档，AI 自动识别题目、答案与解析并生成一套题</p>
      </template>
      <el-button type="primary" @click="handleUpload">去上传题库</el-button>
    </el-empty>
  </div>
</template>

<script setup lang="ts">
import { ref, inject, onMounted, type Ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { FileText } from 'lucide-vue-next'
import { getSubjectSets } from '@/api/subject'
import { usePracticeStore } from '@/stores/practice'
import type { SubjectVO } from '@/api/subject'
import type { QuestionSetVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()

const subjectInfo = inject<Ref<SubjectVO | null>>('subjectInfo', ref<SubjectVO | null>(null))
const subjectId = () => Number(route.params.subjectId)

const loading = ref(false)
const sets = ref<QuestionSetVO[]>([])
const startingId = ref<number | null>(null)
const reviewingId = ref<number | null>(null)

onMounted(loadSets)

async function loadSets() {
  loading.value = true
  try {
    sets.value = await getSubjectSets(subjectId())
  } catch {
    sets.value = []
  } finally {
    loading.value = false
  }
}

async function beginPractice(set: QuestionSetVO) {
  if (!(await confirmReplaceActiveSession())) return
  startingId.value = set.taskId
  try {
    await practiceStore.startSet(set.taskId, set.name, subjectId())
    router.push('/practice')
  } catch (e: any) {
    ElMessage.error(e?.message || '开始做题失败')
  } finally {
    startingId.value = null
  }
}

function openSetRandom(set: QuestionSetVO) {
  router.push({ path: `/subjects/${subjectId()}/practice`, query: { setId: String(set.taskId) } })
}

async function browse(set: QuestionSetVO) {
  if (!(await confirmReplaceActiveSession())) return
  reviewingId.value = set.taskId
  try {
    // 答案查看复用练习界面；store 会预选客观题正确答案，并阻止任何提交写入。
    await practiceStore.startSetAnswerReview(set.taskId, set.name, subjectId())
    router.push('/practice')
  } catch (e: any) {
    ElMessage.error(e?.message || '打开答案查看失败')
  } finally {
    reviewingId.value = null
  }
}

async function confirmReplaceActiveSession(): Promise<boolean> {
  if (!practiceStore.hasActiveSession) return true
  try {
    await ElMessageBox.confirm('当前有未完成的练习，开始新内容将覆盖进度，是否继续？', '提示', {
      confirmButtonText: '继续',
      cancelButtonText: '取消',
      type: 'warning',
    })
    return true
  } catch {
    return false
  }
}

function handleUpload() {
  router.push({
    path: '/import/upload',
    query: { subjectId: String(subjectId()), importType: 'QUESTION_BANK' },
  })
}

function formatDate(iso: string) {
  return iso ? iso.slice(0, 10) : ''
}
</script>

<style scoped>
.subject-questions-view { background: transparent; padding: 8px 0 0; min-height: 400px; }

.view-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 24px;
  flex-wrap: wrap;
  padding-bottom: 16px;
  margin-bottom: 28px;
  border-bottom: 1px solid var(--border-200);
}
.header-titles { min-width: 0; }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.header-aside { display: flex; align-items: flex-end; gap: 20px; flex-shrink: 0; }
.subject-stats { display: flex; gap: 24px; margin: 0; }
.subject-stats .stat { display: flex; flex-direction: column-reverse; gap: 2px; padding-left: 24px; border-left: 1px solid var(--border-200); }
.subject-stats .stat:first-child { padding-left: 0; border-left: none; }
.subject-stats .stat-value { font-family: var(--font-display); font-size: 28px; line-height: 1.1; font-weight: 700; color: var(--text-900); margin: 0; }
.subject-stats .stat-label { font-size: 12px; color: var(--text-500); }

.set-grid {
  list-style: none; margin: 0; padding: 0;
  display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 20px;
}
.set-card {
  display: flex; flex-direction: column; justify-content: space-between;
  padding: 22px; border: 1px solid var(--border-200); border-radius: var(--radius-lg);
  background: var(--bg-surface); transition: border-color var(--dur-fast) var(--ease-out), box-shadow var(--dur-fast) var(--ease-out);
}
.set-card:hover { border-color: var(--primary-100); box-shadow: 0 6px 20px rgba(0,0,0,0.06); }
.set-icon {
  display: inline-flex; align-items: center; justify-content: center; width: 44px; height: 44px;
  border-radius: 12px; background: var(--primary-50); color: var(--primary-700); margin-bottom: 14px;
}
.set-name {
  font-size: 16px; font-weight: 700; color: var(--text-900); margin: 0 0 10px; line-height: 1.4;
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden;
}
.set-meta { display: flex; align-items: center; gap: 12px; margin: 0 0 18px; font-size: 13px; color: var(--text-500); }
.set-count { font-weight: 700; color: var(--primary-700); }
.set-card-actions { display: flex; align-items: center; gap: 8px; }
.set-skeleton { padding: 22px; border: 1px solid var(--border-200); border-radius: var(--radius-lg); }
.empty-text { font-size: 14px; color: var(--text-500); margin: 8px 0 16px; }

@media (max-width: 768px) {
  .view-header { flex-direction: column; align-items: flex-start; gap: 16px; }
  .set-grid { grid-template-columns: 1fr; }
}
</style>
