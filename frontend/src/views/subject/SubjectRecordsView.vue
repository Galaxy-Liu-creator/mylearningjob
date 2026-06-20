<template>
  <div class="subject-records-view">
    <div class="view-header">
      <h2 class="view-title">学习记录</h2>
      <p class="view-desc">本学科的答题历史</p>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />

    <ul v-else-if="items.length" class="record-list">
      <li v-for="r in items" :key="r.id" class="record-item">
        <span class="record-verdict" :class="verdictClass(r.correct)">{{ verdictText(r.correct) }}</span>
        <QuestionTypeBadge :type="r.type" />
        <p class="record-content">{{ r.content }}</p>
        <span class="record-time">{{ humanDuration(r.timeSpent) }}</span>
        <span class="record-date">{{ formatDate(r.createdAt) }}</span>
      </li>
    </ul>

    <el-empty v-else description="本学科暂无答题记录" :image-size="120" />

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
import { useRoute } from 'vue-router'
import QuestionTypeBadge from '@/components/QuestionTypeBadge.vue'
import { getRecords } from '@/api/study'
import { humanDuration } from '@/utils/format'
import type { StudyRecordVO } from '@/types/api'

const route = useRoute()
const subjectId = computed(() => Number(route.params.subjectId))
const items = ref<StudyRecordVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)

onMounted(load)

async function load() {
  loading.value = true
  try {
    const res = await getRecords(page.value, size.value, subjectId.value)
    items.value = res.records
    total.value = res.total
  } catch {
    items.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function onPage(p: number) { page.value = p; load() }
function verdictText(c: boolean | null) { return c === null ? '待评' : c ? '正确' : '错误' }
function verdictClass(c: boolean | null) { return c === null ? 'is-pending' : c ? 'is-correct' : 'is-wrong' }
function formatDate(iso: string) { return iso ? iso.slice(0, 16).replace('T', ' ') : '' }
</script>

<style scoped>
.subject-records-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header { padding-bottom: 16px; margin-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.record-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
.record-item { display: flex; align-items: center; gap: 14px; padding: 14px 0; border-bottom: 1px solid var(--border-200); }
.record-verdict { flex-shrink: 0; width: 40px; font-size: 13px; font-weight: 700; }
.record-verdict.is-correct { color: var(--success-600); }
.record-verdict.is-wrong { color: var(--danger-600); }
.record-verdict.is-pending { color: var(--text-500); }
.record-content { flex: 1; min-width: 0; margin: 0; font-size: 15px; color: var(--text-900); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.record-time, .record-date { flex-shrink: 0; font-size: 13px; color: var(--text-500); }
.pager { margin-top: 24px; justify-content: center; }
</style>
