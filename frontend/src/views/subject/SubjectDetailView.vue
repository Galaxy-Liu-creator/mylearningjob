<template>
  <LearningWorkspace :header="false" flush>
  <div class="subject-detail-view">
    <div class="detail-container">
      <div class="subject-context-row">
      <RouterLink to="/subjects" class="subject-back"><ArrowLeft :size="16" aria-hidden="true" />返回学科中心</RouterLink>
      <p v-if="subject" class="subject-context">{{ subject.name }}</p>
      <p v-else-if="loading" class="subject-context" role="status">加载学科…</p>
      <div v-else class="learning-error" role="alert">{{ subjectError }}<button type="button" class="learning-button is-outline" @click="fetchSubjectDetail">重新加载</button></div>
      </div>
      <nav class="subject-section-nav" aria-label="当前学科功能">
        <RouterLink
          v-for="item in subjectNavigation"
          :key="item.to"
          :to="item.to"
          :class="{ 'is-active': activeMenu === item.to || activeMenu.startsWith(`${item.to}/`) }"
          :aria-current="activeMenu === item.to || activeMenu.startsWith(`${item.to}/`) ? 'page' : undefined"
        >
          <component :is="item.icon" :size="18" :stroke-width="1.7" aria-hidden="true" />
          {{ item.label }}
        </RouterLink>
      </nav>
      <div class="content-area"><router-view /></div>
    </div>
  </div>
  </LearningWorkspace>
</template>

<script setup lang="ts">
import { ref, computed, watch, provide } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, BookOpen, CircleX, History, ListChecks, MessageCircle, Shuffle } from 'lucide-vue-next'
import LearningWorkspace from '@/components/LearningWorkspace.vue'
import { getSubjectDetail } from '@/api/subject'
import type { SubjectVO } from '@/api/subject'

const route = useRoute()

const subject = ref<SubjectVO | null>(null)
const loading = ref(false)
const subjectError = ref('')

// 向学科子视图共享当前学科信息。
provide('subjectInfo', subject)

const subjectId = computed(() => Number(route.params.subjectId))
const subjectNavigation = computed(() => [
  { to: `/subjects/${subjectId.value}/resources`, label: '学习资源', icon: BookOpen },
  { to: `/subjects/${subjectId.value}/questions`, label: '题库', icon: ListChecks },
  { to: `/subjects/${subjectId.value}/practice`, label: '随机练习', icon: Shuffle },
  { to: `/subjects/${subjectId.value}/wrong-book`, label: '错题本', icon: CircleX },
  { to: `/subjects/${subjectId.value}/records`, label: '学习记录', icon: History },
  { to: `/subjects/${subjectId.value}/assistant`, label: 'AI 助教', icon: MessageCircle },
])
// 资源详情页归「学习资源」菜单项；套题浏览页归「题库」菜单项，保持其高亮
const activeMenu = computed(() => {
  if (route.name === 'subject-resource-detail') {
    return `/subjects/${subjectId.value}/resources`
  }
  if (route.name === 'subject-set-browse') {
    return `/subjects/${subjectId.value}/questions`
  }
  return route.path
})

const fetchSubjectDetail = async () => {
  if (!subjectId.value || isNaN(subjectId.value)) {
    ElMessage.error('学科ID无效')
    return
  }

  loading.value = true
  subjectError.value = ''
  try {
    subject.value = await getSubjectDetail(subjectId.value)
  } catch (error: any) {
    subjectError.value = error.message || '获取学科详情失败'
    ElMessage.error(subjectError.value)
    subject.value = null
  } finally {
    loading.value = false
  }
}

// 监听路由变化
watch(
  () => route.params.subjectId,
  (newId) => {
    if (newId) {
      fetchSubjectDetail()
    }
  },
  { immediate: true }
)

</script>

<style scoped>
.subject-detail-view { min-height: calc(100svh - 77px); background: transparent; }
.detail-container { max-width: 1480px; margin-inline: auto; }
.subject-context-row { display: flex; align-items: center; flex-wrap: wrap; gap: 10px 20px; padding: 24px 32px 8px; }
.subject-back { display: inline-flex; align-items: center; gap: 7px; min-height: 36px; color: var(--primary-700); font-size: 13px; text-decoration: none; }
.subject-back:hover { text-decoration: underline; text-underline-offset: 4px; }
.subject-context { margin: 0; padding: 0; color: var(--text-700); font-size: 15px; font-weight: 600; overflow-wrap: anywhere; }
.subject-section-nav { display: flex; align-items: center; flex-wrap: wrap; gap: 4px 10px; padding: 8px 20px 12px; border-bottom: 1px solid var(--border-200); }
.subject-section-nav a { display: inline-flex; align-items: center; gap: 8px; min-height: 40px; padding: 8px 12px; border-radius: 7px; font-size: 14px; line-height: 24px; color: var(--text-500); text-decoration: none; transition: color 160ms ease, background-color 160ms ease; }
.subject-section-nav a:hover { color: var(--primary-700); background: var(--primary-50); }
.subject-section-nav a.is-active { color: var(--primary-700); background: transparent; box-shadow: inset 0 -2px var(--primary-600); border-radius: 0; font-weight: 600; }
.content-area { padding: 24px 32px 40px; min-width: 0; }
@media (max-width: 1180px) { .subject-context-row { padding-inline: 24px; } .subject-section-nav { padding-inline: 12px; } .content-area { padding-inline: 24px; } }
@media (max-width: 880px) { .subject-context-row { padding-inline: 18px; } .subject-section-nav { gap: 4px; padding-inline: 6px; } .content-area { padding: 20px 18px 36px; } }
</style>
