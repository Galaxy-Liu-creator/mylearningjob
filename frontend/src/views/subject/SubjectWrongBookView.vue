<template>
  <div class="subject-wrong-book-view">
    <div class="view-header">
      <h2 class="view-title">错题本</h2>
      <p class="view-desc">复习本学科做错的题目</p>
    </div>

    <div class="toolbar">
      <el-radio-group v-model="resolved" @change="reload">
        <el-radio-button :value="0">待攻克</el-radio-button>
        <el-radio-button :value="1">已解决</el-radio-button>
      </el-radio-group>
      <el-radio-group v-model="sort" @change="reload">
        <el-radio-button value="recent">最近</el-radio-button>
        <el-radio-button value="most">最常错</el-radio-button>
      </el-radio-group>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />

    <ul v-else-if="items.length" class="wrong-list">
      <li v-for="w in items" :key="w.id" class="wrong-item">
        <div class="wrong-main">
          <QuestionTypeBadge :type="w.type" />
          <p class="wrong-content">{{ w.content }}</p>
        </div>
        <div class="wrong-aside">
          <span class="wrong-count">错 {{ w.wrongCount }} 次</span>
          <el-button size="small" type="primary" :loading="redoingId === w.questionId" @click="redo(w)">重做</el-button>
          <el-button size="small" text @click="remove(w)">移出</el-button>
        </div>
      </li>
    </ul>

    <el-empty v-else description="本学科暂无错题" :image-size="120" />

    <el-pagination
      v-if="total > size"
      class="pager"
      layout="prev, pager, next"
      :total="total"
      :page-size="size"
      :current-page="page"
      @current-change="onPage"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import { getWrongQuestions, removeWrongQuestion } from '@/api/study'
import { usePracticeStore } from '@/stores/practice'
import type { WrongQuestionVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()

const subjectId = computed(() => Number(route.params.subjectId))
const items = ref<WrongQuestionVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const sort = ref<'recent' | 'most'>('recent')
const resolved = ref<0 | 1>(0)
const loading = ref(false)
const redoingId = ref<number | null>(null)

onMounted(load)

async function load() {
  loading.value = true
  try {
    const res = await getWrongQuestions({
      page: page.value, size: size.value, sort: sort.value,
      resolved: resolved.value, subjectId: subjectId.value,
    })
    items.value = res.records
    total.value = res.total
  } catch {
    items.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function reload() { page.value = 1; load() }
function onPage(p: number) { page.value = p; load() }

async function redo(w: WrongQuestionVO) {
  redoingId.value = w.questionId
  try {
    await practiceStore.startSingle(w.questionId, '错题重做')
    router.push('/practice')
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    redoingId.value = null
  }
}

async function remove(w: WrongQuestionVO) {
  try {
    await removeWrongQuestion(w.questionId)
    ElMessage.success('已移出错题本')
    load()
  } catch {
    // 拦截器已 Toast
  }
}
</script>

<style scoped>
.subject-wrong-book-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header { padding-bottom: 16px; margin-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.toolbar { display: flex; justify-content: space-between; gap: 16px; flex-wrap: wrap; margin-bottom: 20px; }
.wrong-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
.wrong-item { display: flex; align-items: center; gap: 16px; padding: 18px 0; border-bottom: 1px solid var(--border-200); }
.wrong-main { display: flex; align-items: center; gap: 12px; min-width: 0; flex: 1; }
.wrong-content { margin: 0; font-size: 15px; color: var(--text-900); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.wrong-aside { display: flex; align-items: center; gap: 10px; flex-shrink: 0; }
.wrong-count { font-size: 13px; color: var(--danger-600); }
.pager { margin-top: 24px; justify-content: center; }
</style>
