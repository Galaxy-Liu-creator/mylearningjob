<template>
  <div class="subject-wrong-book-view">
    <div class="view-header">
      <h2 class="view-title">错题本</h2>
      <p class="view-desc">按套题归类，复习本学科做错的题目</p>
    </div>

    <div class="toolbar">
      <el-radio-group v-model="resolved" @change="load">
        <el-radio-button :value="0">待攻克</el-radio-button>
        <el-radio-button :value="1">已解决</el-radio-button>
      </el-radio-group>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />

    <QuestionSetGroupList
      v-else-if="groups.length"
      mode="wrong"
      :groups="groups"
      @open="open"
    />

    <el-empty v-else description="本学科暂无错题" :image-size="120" />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import QuestionSetGroupList from '@/components/QuestionSetGroupList.vue'
import { getWrongSets } from '@/api/study'
import type { RecordSetGroupVO, WrongSetGroupVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const subjectId = computed(() => Number(route.params.subjectId))
const groups = ref<WrongSetGroupVO[]>([])
const resolved = ref<0 | 1>(0)
const loading = ref(false)

onMounted(load)

async function load() {
  loading.value = true
  try {
    groups.value = await getWrongSets({ resolved: resolved.value, subjectId: subjectId.value })
  } catch {
    groups.value = []
  } finally {
    loading.value = false
  }
}

function open(group: RecordSetGroupVO | WrongSetGroupVO) {
  router.push({
    path: `/subjects/${subjectId.value}/wrong-book/set/${group.taskId ?? 'none'}`,
    query: { name: group.name ?? '散题（未归入套题）', resolved: String(resolved.value) },
  })
}
</script>

<style scoped>
.subject-wrong-book-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header { padding-bottom: 16px; margin-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.toolbar { display: flex; justify-content: flex-start; gap: 16px; flex-wrap: wrap; margin-bottom: 20px; }
</style>
