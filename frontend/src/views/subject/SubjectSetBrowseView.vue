<template>
  <div class="set-browse-view">
    <!-- 页头 -->
    <div class="view-header">
      <div class="header-titles">
        <h2 class="view-title">套题详情 · 查看答案</h2>
        <p class="view-desc">逐题附正确答案、解析与 AI 解析</p>
      </div>
      <div class="header-aside">
        <el-button type="primary" @click="startPractice">开始做题</el-button>
        <el-button @click="backToList">返回套题列表</el-button>
      </div>
    </div>

    <!-- 加载骨架屏 -->
    <div v-if="loading" class="question-list">
      <el-skeleton v-for="i in 3" :key="i" animated class="question-skeleton">
        <template #template>
          <el-skeleton-item variant="text" style="width: 30%" />
          <el-skeleton-item variant="text" style="width: 100%; margin-top: 14px" />
          <el-skeleton-item variant="text" style="width: 90%; margin-top: 8px" />
          <el-skeleton-item variant="text" style="width: 60%; margin-top: 8px" />
        </template>
      </el-skeleton>
    </div>

    <!-- 题目列表 -->
    <ol v-else-if="questions.length > 0" class="question-list">
      <li v-for="(q, index) in questions" :key="q.id" class="question-item">
        <div class="q-top">
          <span class="q-index font-mono">{{ String(index + 1).padStart(2, '0') }}</span>
          <QuestionTypeBadge :type="q.type" />
          <DifficultyStars :value="q.difficulty" />
        </div>

        <p class="q-content">{{ q.content }}</p>

        <div v-if="q.options.length" class="q-options">
          <OptionItem
            v-for="opt in q.options"
            :key="opt.label"
            :label="opt.label"
            :content="opt.content"
            :multiple="q.type === 'MULTIPLE'"
            disabled
            :state="isCorrectOption(q, opt.label) ? 'correct' : 'idle'"
          />
        </div>

        <div class="q-answer">
          <template v-if="q.type === 'ESSAY'">
            <span class="answer-label">参考答案</span>
            <p class="answer-text">{{ q.referenceAnswer || '暂无参考答案' }}</p>
          </template>
          <template v-else>
            <span class="answer-label">正确答案</span>
            <strong class="answer-value font-mono">{{ q.answer || '—' }}</strong>
          </template>
        </div>

        <div v-if="q.analysis" class="q-analysis">
          <span class="analysis-label">解析</span>
          <p class="analysis-text">{{ q.analysis }}</p>
        </div>

        <!-- AI 解析 -->
        <div class="q-ai">
          <button
            type="button"
            class="ai-toggle"
            :disabled="aiLoading.has(q.id)"
            @click="toggleAi(q)"
          >
            <Sparkles :size="15" :stroke-width="1.75" aria-hidden="true" />
            {{ aiLoading.has(q.id) ? '生成中…' : aiShown.has(q.id) ? '收起 AI 解析' : 'AI 解析' }}
          </button>

          <div v-if="aiShown.has(q.id) && aiResults.get(q.id)" class="ai-panel">
            <div v-if="aiResults.get(q.id)!.explanation.knowledgePoints?.length" class="ai-section">
              <div class="ai-section-title">📚 知识点</div>
              <ul class="ai-list">
                <li v-for="(p, i) in aiResults.get(q.id)!.explanation.knowledgePoints" :key="i">{{ p }}</li>
              </ul>
            </div>
            <div v-if="aiResults.get(q.id)!.explanation.solutionSteps?.length" class="ai-section">
              <div class="ai-section-title">📝 解题步骤</div>
              <ol class="ai-list">
                <li v-for="(s, i) in aiResults.get(q.id)!.explanation.solutionSteps" :key="i">{{ s }}</li>
              </ol>
            </div>
            <div v-if="aiResults.get(q.id)!.explanation.similarTip" class="ai-section">
              <div class="ai-section-title">💡 举一反三</div>
              <p class="ai-tip">{{ aiResults.get(q.id)!.explanation.similarTip }}</p>
            </div>
          </div>
        </div>
      </li>
    </ol>

    <!-- 空状态 -->
    <el-empty v-else description="该套题暂无题目" :image-size="120" />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Sparkles } from 'lucide-vue-next'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import DifficultyStars from '@/components/DifficultyStars.vue'
import OptionItem from '@/components/OptionItem.vue'
import { getSetQuestions, getAiExplanation } from '@/api/question'
import { usePracticeStore } from '@/stores/practice'
import type { AiExplanationVO, QuestionDetailVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()

const subjectId = computed(() => Number(route.params.subjectId))
const taskId = computed(() => Number(route.params.taskId))

const loading = ref(false)
const questions = ref<QuestionDetailVO[]>([])

const aiResults = ref(new Map<number, AiExplanationVO>())
const aiLoading = ref(new Set<number>())
const aiShown = ref(new Set<number>())

onMounted(loadQuestions)

async function loadQuestions() {
  loading.value = true
  try {
    questions.value = await getSetQuestions(taskId.value, 'view')
  } catch {
    // 拦截器已 Toast
    questions.value = []
  } finally {
    loading.value = false
  }
}

/** 选择题：判断某选项是否为正确答案（answer 形如 "A" 或 "A,C"） */
function isCorrectOption(q: QuestionDetailVO, label: string): boolean {
  if (!q.answer) return false
  return q.answer.split(',').map((s) => s.trim()).includes(label)
}

async function toggleAi(q: QuestionDetailVO) {
  if (aiShown.value.has(q.id)) {
    aiShown.value.delete(q.id)
    return
  }
  if (aiResults.value.has(q.id)) {
    aiShown.value.add(q.id)
    return
  }
  aiLoading.value.add(q.id)
  try {
    const result = await getAiExplanation(q.id, {
      userAnswer: q.answer || q.referenceAnswer || '查看解析',
    })
    aiResults.value.set(q.id, result)
    aiShown.value.add(q.id)
  } catch (error: any) {
    ElMessage.error(error?.message || 'AI 解析生成失败')
  } finally {
    aiLoading.value.delete(q.id)
  }
}

async function startPractice() {
  try {
    await practiceStore.startSet(taskId.value, '套题练习')
    router.push('/practice')
  } catch (e: any) {
    ElMessage.error(e?.message || '开始做题失败')
  }
}

function backToList() {
  router.push({ path: `/subjects/${subjectId.value}/questions` })
}
</script>

<style scoped>
.set-browse-view {
  background: transparent;
  padding: 8px 0 0;
  min-height: 400px;
}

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

.view-title {
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 700;
  color: var(--text-900);
  margin: 0 0 6px 0;
}

.view-desc {
  font-size: 14px;
  color: var(--text-500);
  margin: 0;
}

.header-aside {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.question-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
}

.question-item {
  padding: 28px 0;
  border-bottom: 1px solid var(--border-200);
}

.question-item:last-child { border-bottom: none; }

.question-skeleton {
  padding: 28px 0;
  border-bottom: 1px solid var(--border-200);
}

.q-top {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}

.q-index {
  font-size: 14px;
  font-weight: 700;
  color: var(--text-500);
}

.q-content {
  font-size: 16px;
  line-height: 28px;
  color: var(--text-900);
  margin: 0 0 16px 0;
  white-space: pre-wrap;
}

.q-options {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 16px;
}

.q-answer {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
  padding: 12px 16px;
  background: var(--primary-50);
  border-radius: var(--radius-md);
}

.answer-label,
.analysis-label {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 700;
  color: var(--primary-700);
  letter-spacing: 0.04em;
}

.answer-value {
  font-size: 16px;
  font-weight: 700;
  color: var(--primary-700);
}

.answer-text {
  margin: 0;
  font-size: 14px;
  line-height: 24px;
  color: var(--text-700);
  white-space: pre-wrap;
}

.q-analysis {
  margin-top: 12px;
  padding-left: 16px;
  border-left: 2px solid var(--border-200);
}

.analysis-text {
  margin: 6px 0 0;
  font-size: 14px;
  line-height: 24px;
  color: var(--text-700);
  white-space: pre-wrap;
}

.q-ai { margin-top: 16px; }

.ai-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 16px;
  border: 1px solid var(--border-200);
  border-radius: 999px;
  font-size: 13px;
  font-weight: 500;
  color: var(--primary-700);
  background: transparent;
  transition: background-color var(--dur-fast) var(--ease-out), border-color var(--dur-fast) var(--ease-out);
}

.ai-toggle:hover:not(:disabled) {
  background: var(--primary-50);
  border-color: var(--primary-100);
}

.ai-toggle:disabled { opacity: 0.6; cursor: wait; }

.ai-panel {
  margin-top: 14px;
  padding: 18px 20px;
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
}

.ai-section + .ai-section {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px dashed var(--border-200);
}

.ai-section-title {
  font-size: 13px;
  font-weight: 700;
  color: var(--text-900);
  margin-bottom: 8px;
}

.ai-list {
  margin: 0;
  padding-left: 20px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.ai-list li {
  font-size: 14px;
  line-height: 22px;
  color: var(--text-700);
}

.ai-tip {
  margin: 0;
  font-size: 14px;
  line-height: 22px;
  color: var(--text-700);
}

@media (max-width: 768px) {
  .view-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 16px;
  }
  .q-content { font-size: 15px; }
}
</style>
