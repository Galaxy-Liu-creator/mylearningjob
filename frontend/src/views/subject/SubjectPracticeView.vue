<template>
  <div class="subject-practice-view">
    <div class="view-header">
      <h2 class="view-title">随机练习</h2>
      <p class="view-desc">从本学科题库中随机抽题练习</p>
    </div>

    <div class="practice-config">
      <div class="config-row">
        <span class="config-label">题量</span>
        <el-radio-group v-model="count">
          <el-radio-button :value="10">10 题</el-radio-button>
          <el-radio-button :value="20">20 题</el-radio-button>
          <el-radio-button :value="30">30 题</el-radio-button>
          <el-radio-button :value="0">全部</el-radio-button>
        </el-radio-group>
      </div>
      <div class="config-row">
        <span class="config-label">题型</span>
        <el-checkbox-group v-model="types">
          <el-checkbox-button value="SINGLE">单选</el-checkbox-button>
          <el-checkbox-button value="MULTIPLE">多选</el-checkbox-button>
          <el-checkbox-button value="JUDGE">判断</el-checkbox-button>
          <el-checkbox-button value="ESSAY">大题</el-checkbox-button>
        </el-checkbox-group>
      </div>
      <el-button type="primary" size="large" :loading="starting" @click="start">开始练习</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { usePracticeStore } from '@/stores/practice'
import { usePreferenceStore } from '@/stores/preference'

const route = useRoute()
const router = useRouter()
const practiceStore = usePracticeStore()
const preferenceStore = usePreferenceStore()

const subjectId = computed(() => Number(route.params.subjectId))
// 默认题数取自偏好设置（/settings/preference）
const count = ref<number>(preferenceStore.practiceCount)
const types = ref<string[]>([])
const starting = ref(false)

async function start() {
  if (practiceStore.hasActiveSession) {
    try {
      await ElMessageBox.confirm('当前有未完成的练习，开始新练习将覆盖进度，是否继续？', '提示', {
        confirmButtonText: '开始新练习', cancelButtonText: '取消', type: 'warning',
      })
    } catch { return }
  }
  starting.value = true
  try {
    await practiceStore.startSubjectRandom(subjectId.value, {
      count: count.value,
      types: types.value.length ? types.value.join(',') : undefined,
      title: '随机练习',
    })
    router.push('/practice')
  } catch (e: any) {
    ElMessage.error(e?.message || '开始练习失败')
  } finally {
    starting.value = false
  }
}
</script>

<style scoped>
.subject-practice-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header { padding-bottom: 16px; margin-bottom: 28px; border-bottom: 1px solid var(--border-200); }
.view-title { font-family: var(--font-display); font-size: 24px; font-weight: 700; color: var(--text-900); margin: 0 0 6px; }
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
.practice-config { display: flex; flex-direction: column; gap: 24px; max-width: 560px; }
.config-row { display: flex; align-items: center; gap: 16px; }
.config-label { width: 48px; flex-shrink: 0; font-size: 14px; font-weight: 600; color: var(--text-700); }
</style>
