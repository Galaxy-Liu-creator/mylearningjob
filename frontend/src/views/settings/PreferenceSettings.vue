<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { BookOpen, Check, Download, Monitor, Moon, Settings2, Sun, Target, Type } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import AppButton from '@/components/AppButton.vue'
import '@/styles/learning-feedback.css'
import {
  usePreferenceStore,
  FONT_SCALE_MAP,
  PRACTICE_COUNT_OPTIONS,
  DAILY_GOAL_OPTIONS,
} from '@/stores/preference'
import type { FontScale, ThemePreference } from '@/stores/preference'
import { downloadCsv } from '@/utils/csv'

const preferenceStore = usePreferenceStore()

const themeOptions: Array<{ value: ThemePreference; label: string; icon: typeof Sun }> = [
  { value: 'light', label: '浅色模式', icon: Sun },
  { value: 'dark', label: '深色模式', icon: Moon },
  { value: 'system', label: '跟随系统', icon: Monitor },
]

const fontOptions: Array<{ value: FontScale; label: string }> = [
  { value: 's', label: '小' },
  { value: 'm', label: '标准' },
  { value: 'l', label: '大' },
  { value: 'xl', label: '特大' },
]

const currentScale = computed(() => FONT_SCALE_MAP[preferenceStore.fontScale])

/* ---------- CSV 导出（UTF-8 BOM 防 Excel 乱码） ---------- */
const TYPE_LABEL: Record<string, string> = {
  SINGLE: '单选',
  MULTIPLE: '多选',
  JUDGE: '判断',
  ESSAY: '简答',
}

const wrongExportError = ref('')
const recordExportError = ref('')
const exportingWrong = ref(false)
const exportingRecords = ref(false)

async function exportWrong() {
  if (exportingWrong.value) return
  wrongExportError.value = ''
  exportingWrong.value = true
  try {
    const rows: string[][] = []
    let page = 1
    for (;;) {
      const res = await studyApi.getWrongQuestions({ page, size: 100 })
      rows.push(
        ...res.records.map((w) => [
          w.content,
          TYPE_LABEL[w.type] ?? w.type,
          w.categoryName,
          String(w.wrongCount),
          w.lastWrongAt,
          w.resolved === 1 ? '已攻克' : '未攻克',
        ]),
      )
      if (page * 100 >= res.total) break
      page += 1
    }
    if (!rows.length) {
      ElMessage.info('错题本为空，无可导出数据')
      return
    }
    downloadCsv('错题本.csv', ['题目', '题型', '章节', '错误次数', '最近错误时间', '状态'], rows)
    ElMessage.success(`已导出 ${rows.length} 条错题`)
  } catch {
    wrongExportError.value = '错题本导出失败，请重试。'
  } finally {
    exportingWrong.value = false
  }
}

async function exportRecords() {
  if (exportingRecords.value) return
  recordExportError.value = ''
  exportingRecords.value = true
  try {
    const rows: string[][] = []
    let page = 1
    for (;;) {
      const res = await studyApi.getRecords(page, 100)
      rows.push(
        ...res.records.map((r) => [
          r.content,
          TYPE_LABEL[r.type] ?? r.type,
          r.correct === null ? '待自评' : r.correct ? '正确' : '错误',
          r.userAnswer,
          String(r.timeSpent),
          r.createdAt,
        ]),
      )
      if (page * 100 >= res.total) break
      page += 1
    }
    if (!rows.length) {
      ElMessage.info('暂无答题记录，无可导出数据')
      return
    }
    downloadCsv('答题记录.csv', ['题目', '题型', '判定', '我的作答', '用时（秒）', '作答时间'], rows)
    ElMessage.success(`已导出 ${rows.length} 条记录`)
  } catch {
    recordExportError.value = '答题记录导出失败，请重试。'
  } finally {
    exportingRecords.value = false
  }
}
</script>

<template>
  <div class="preference-settings" data-testid="preference-page" data-state="ready">
    <h1 class="visually-hidden">偏好设置</h1>
    <div class="preference-layout">
      <div class="preference-controls">
        <section class="settings-section" aria-labelledby="theme-heading">
          <h2 id="theme-heading" class="learning-section-title"><Sun :size="20" aria-hidden="true" />外观主题</h2>
          <fieldset class="theme-options">
            <legend class="visually-hidden">外观主题</legend>
            <label v-for="opt in themeOptions" :key="opt.value" class="theme-option" :class="{ 'is-active': preferenceStore.theme === opt.value }">
              <input type="radio" name="theme" :value="opt.value" :checked="preferenceStore.theme === opt.value" @change="preferenceStore.setTheme(opt.value)" />
              <component :is="opt.icon" :size="24" :stroke-width="1.6" aria-hidden="true" />
              <span>{{ opt.label }}</span>
              <Check v-if="preferenceStore.theme === opt.value" class="theme-check" :size="15" aria-hidden="true" />
            </label>
          </fieldset>
        </section>

        <section class="settings-section" aria-labelledby="font-heading">
          <div class="section-heading">
            <h2 id="font-heading" class="learning-section-title"><Type :size="20" aria-hidden="true" />显示大小</h2>
            <output class="scale-value" aria-live="polite">{{ Math.round(currentScale * 100) }}%</output>
          </div>
          <fieldset class="segmented font-options">
            <legend class="visually-hidden">显示大小</legend>
            <label v-for="opt in fontOptions" :key="opt.value" class="segment" :class="{ 'is-active': preferenceStore.fontScale === opt.value }">
              <input type="radio" name="font-scale" :value="opt.value" :checked="preferenceStore.fontScale === opt.value" @change="preferenceStore.setFontScale(opt.value)" />
              <span>{{ opt.label }}</span>
            </label>
          </fieldset>
        </section>

        <section class="settings-section" aria-labelledby="practice-heading">
          <h2 id="practice-heading" class="learning-section-title"><Settings2 :size="20" aria-hidden="true" />练习偏好</h2>
          <div class="preference-row">
            <h3 class="pref-label">默认题数</h3>
            <fieldset class="segmented">
              <legend class="visually-hidden">默认题数</legend>
              <label v-for="n in PRACTICE_COUNT_OPTIONS" :key="n" class="segment" :class="{ 'is-active': preferenceStore.practiceCount === n }">
                <input type="radio" name="practice-count" :value="n" :checked="preferenceStore.practiceCount === n" @change="preferenceStore.setPracticeCount(n)" />
                <span>{{ n }} 题</span>
              </label>
            </fieldset>
          </div>
          <div class="preference-row switch-row">
            <h3 class="pref-label">答对自动跳题</h3>
            <button type="button" class="auto-advance-switch" role="switch" :aria-checked="preferenceStore.autoAdvance" aria-label="答对自动跳题" @click="preferenceStore.setAutoAdvance(!preferenceStore.autoAdvance)"><span aria-hidden="true" /></button>
          </div>
        </section>

        <section class="settings-section" aria-labelledby="goal-heading">
          <h2 id="goal-heading" class="learning-section-title"><Target :size="20" aria-hidden="true" />每日目标</h2>
          <fieldset class="segmented goal-options">
            <legend class="visually-hidden">每日目标题数</legend>
            <label v-for="n in DAILY_GOAL_OPTIONS" :key="n" class="segment" :class="{ 'is-active': preferenceStore.dailyGoal === n }">
              <input type="radio" name="daily-goal" :value="n" :checked="preferenceStore.dailyGoal === n" @change="preferenceStore.setDailyGoal(n)" />
              <span>{{ n }} 题</span>
            </label>
          </fieldset>
        </section>

        <section class="settings-section export-section" aria-labelledby="export-heading">
          <h2 id="export-heading" class="learning-section-title"><Download :size="20" aria-hidden="true" />数据导出</h2>
          <div class="export-row">
            <AppButton variant="secondary" :loading="exportingWrong" data-testid="export-wrong" @click="exportWrong"><Download :size="16" aria-hidden="true" />{{ wrongExportError ? '重试导出错题本' : '导出错题本' }}</AppButton>
            <AppButton variant="secondary" :loading="exportingRecords" data-testid="export-records" @click="exportRecords"><Download :size="16" aria-hidden="true" />{{ recordExportError ? '重试导出答题记录' : '导出答题记录' }}</AppButton>
          </div>
          <p v-if="wrongExportError" class="export-error" role="alert">{{ wrongExportError }}</p>
          <p v-if="recordExportError" class="export-error" role="alert">{{ recordExportError }}</p>
        </section>
      </div>

      <aside class="reading-preview" aria-labelledby="preview-heading" data-testid="reading-preview">
        <div class="preview-sticky">
          <h2 id="preview-heading" class="learning-section-title"><BookOpen :size="20" aria-hidden="true" />阅读预览</h2>
          <article class="preview-paper">
            <h3 class="preview-title font-display">现代密码学的基本思想</h3>
            <p>现代密码学研究如何在不安全的信道上实现信息的机密性、完整性与可认证性。</p>
            <h4 class="font-display">密码学的核心目标</h4>
            <ul>
              <li><strong>机密性</strong><span>只有授权方能够读取信息。</span></li>
              <li><strong>完整性</strong><span>信息在传输中保持完整。</span></li>
              <li><strong>可认证性</strong><span>确认信息来源的真实身份。</span></li>
            </ul>
          </article>
        </div>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.preference-layout { display: grid; grid-template-columns: minmax(0, 1.1fr) minmax(280px, .9fr); gap: 40px; align-items: start; }
.preference-controls { min-width: 0; }
.settings-section { padding-block: 26px; border-bottom: 1px solid var(--border-200); }
.settings-section:first-child { padding-top: 0; }
.learning-section-title { margin-bottom: 20px; }
.section-heading { display: flex; align-items: baseline; justify-content: space-between; gap: 16px; }
.scale-value { color: var(--text-500); font-size: 13px; font-variant-numeric: tabular-nums; }
fieldset { min-width: 0; padding: 0; border: 0; }
.theme-options { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; }
.theme-option { position: relative; display: flex; flex-direction: column; gap: 18px; padding: 18px 14px; border: 1px solid var(--border-200); border-radius: 7px; color: var(--text-700); font-size: 13px; font-weight: 600; cursor: pointer; }
.theme-option > svg { color: var(--text-500); }
.theme-option.is-active { border-color: var(--primary-600); background: var(--primary-50); color: var(--primary-700); }
.theme-option.is-active > svg { color: var(--primary-600); }
.theme-option .theme-check { position: absolute; top: 17px; right: 12px; }
.theme-option:hover { border-color: var(--primary-500); }
.theme-option input, .segment input { position: absolute; width: 1px; height: 1px; opacity: 0; }
.theme-option:has(input:focus-visible), .segment:has(input:focus-visible) { outline: 2px solid var(--primary-600); outline-offset: 4px; }
.segmented { display: flex; flex-wrap: wrap; gap: 4px; padding: 4px; width: fit-content; border: 1px solid var(--border-200); border-radius: 7px; background: var(--bg-page); }
.segment { position: relative; display: inline-flex; justify-content: center; align-items: center; min-height: 36px; padding: 7px 16px; border-radius: 4px; color: var(--text-700); font-size: 13px; line-height: 20px; white-space: nowrap; cursor: pointer; transition: background-color 160ms ease, color 160ms ease; }
.segment:hover { background: var(--primary-100); }
.segment.is-active { background: var(--primary-600); color: #fff; font-weight: 600; }
.font-options { width: 100%; }
.font-options .segment { flex: 1; }
.preference-row { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 14px; }
.preference-row + .preference-row { margin-top: 24px; }
.pref-label { margin: 0; color: var(--text-900); font-size: 14px; font-weight: 500; }
.switch-row { flex-wrap: nowrap; }
.auto-advance-switch { display: flex; align-items: center; flex-shrink: 0; width: 44px; height: 32px; padding: 5px 0; border-radius: 6px; }
.auto-advance-switch span { position: relative; display: block; width: 40px; height: 22px; background: var(--text-500); border-radius: 20px; }
.auto-advance-switch span::after { content: ''; position: absolute; width: 16px; height: 16px; left: 3px; top: 3px; border-radius: 50%; background: var(--bg-surface); transition: transform 160ms ease; }
.auto-advance-switch[aria-checked='true'] span { background: var(--primary-600); }
.auto-advance-switch[aria-checked='true'] span::after { transform: translateX(18px); }
.export-section .learning-section-title { margin-bottom: 0; }
.export-row { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 16px; }
.export-row :deep(.app-btn) { height: auto; min-height: 40px; padding: 10px 16px; border-radius: 7px; font-size: 13px; }
.export-error { color: var(--danger-600); margin-top: 10px; font-size: 13px; }
.reading-preview { align-self: stretch; min-width: 0; padding-left: 32px; border-left: 1px solid var(--border-200); }
.preview-sticky { position: sticky; top: 108px; }
.preview-paper { padding: 28px; background: var(--bg-page); border-radius: 8px; }
.preview-title { margin-bottom: 20px; font-size: 26px; line-height: 1.6; font-weight: 700; letter-spacing: -.025em; text-wrap: balance; }
.preview-paper p { font-size: 15px; line-height: 1.95; }
.preview-paper h4 { font-size: 18px; margin: 28px 0 14px; }
.preview-paper li { display: flex; flex-direction: column; gap: 2px; padding-block: 12px; border-bottom: 1px solid var(--border-200); font-size: 14px; line-height: 1.8; }
.preview-paper li:first-child { padding-top: 0; }
.preview-paper li:last-child { border-bottom: 0; padding-bottom: 0; }
.preview-paper strong { color: var(--primary-700); font-weight: 600; }
html.dark .segment.is-active { color: var(--ink-900); }
@media (min-width: 1600px) { .preference-layout { gap: 56px; } .reading-preview { padding-left: 48px; } }
@media (max-width: 1180px) { .preference-layout { grid-template-columns: minmax(0, 1fr) minmax(250px, .85fr); gap: 24px; } .reading-preview { padding-left: 24px; } .preview-paper { padding: 22px; } .theme-option { padding-inline: 10px; } .theme-check { display: none; } .segment { padding-inline: 12px; } }
@media (max-width: 950px) { .preference-layout { grid-template-columns: minmax(0, 1fr); } .reading-preview { border-left: 0; padding: 8px 0 0; } .preview-sticky { position: static; } }
</style>
