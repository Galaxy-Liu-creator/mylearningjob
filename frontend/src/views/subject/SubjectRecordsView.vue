<template>
  <div class="subject-records-view">
    <div class="view-header">
      <h2 class="view-title">学习记录</h2>
      <p class="view-desc">按套题归类，点开查看本学科的答题历史</p>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />

    <QuestionSetGroupList
      v-else-if="groups.length"
      mode="records"
      :groups="groups"
      @open="open"
    />

    <el-empty v-else description="本学科暂无答题记录" :image-size="120" />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import QuestionSetGroupList from '@/components/QuestionSetGroupList.vue'
import { getRecordSets } from '@/api/study'
import type { RecordSetGroupVO, WrongSetGroupVO } from '@/types/api'

const route = useRoute()
const router = useRouter()
const subjectId = computed(() => Number(route.params.subjectId))
const groups = ref<RecordSetGroupVO[]>([])
const loading = ref(false)

onMounted(load)

async function load() {
  loading.value = true
  try {
    groups.value = await getRecordSets(subjectId.value)
  } catch {
    groups.value = []
  } finally {
    loading.value = false
  }
}

function open(group: RecordSetGroupVO | WrongSetGroupVO) {
  router.push({
    path: `/subjects/${subjectId.value}/records/set/${group.taskId ?? 'none'}`,
    query: { name: group.name ?? '散题（未归入套题）' },
  })
}
</script>

<style scoped>
.subject-records-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header { padding-bottom: 16px; margin-bottom: 20px; border-bottom: 1px solid var(--border-200); }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
</style>
