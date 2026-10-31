<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { BookOpen, Check, Download, Monitor, Moon, Sun } from 'lucide-vue-next'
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
const currentFontLabel = computed(() => fontOptions.find(option => option.value === preferenceStore.fontScale)?.label)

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
        <section class="settings-section appearance-section" aria-labelledby="theme-heading">
          <div class="section-heading"><h2 id="theme-heading">外观与显示</h2><span class="instant-status">即时生效</span></div>
          <fieldset class="theme-options">
            <legend class="visually-hidden">外观主题</legend>
            <label v-for="opt in themeOptions" :key="opt.value" class="theme-option" :class="{ 'is-active': preferenceStore.theme === opt.value }">
              <input type="radio" name="theme" :value="opt.value" :checked="preferenceStore.theme === opt.value" @change="preferenceStore.setTheme(opt.value)" />
              <span class="theme-screen" :class="`theme-screen-${opt.value}`" aria-hidden="true"><span class="mini-top"><i /><i /><i /></span><span class="mini-sidebar"><i /><i /><i /></span><span class="mini-content"><i /><i /><i /></span></span>
              <span class="theme-caption">{{ opt.label }}<span class="theme-dot" aria-hidden="true" /></span>
            </label>
          </fieldset>
          <div class="preference-row font-row">
            <div><h3 id="font-heading" class="pref-label">显示大小</h3><output class="scale-value" aria-live="polite">{{ currentFontLabel }} · {{ Math.round(currentScale * 100) }}%</output></div>
            <fieldset class="segmented font-options" aria-labelledby="font-heading">
              <label v-for="opt in fontOptions" :key="opt.value" class="segment" :class="{ 'is-active': preferenceStore.fontScale === opt.value }"><input type="radio" name="font-scale" :value="opt.value" :checked="preferenceStore.fontScale === opt.value" @change="preferenceStore.setFontScale(opt.value)" /><span>{{ opt.label }}</span></label>
            </fieldset>
          </div>
        </section>
        <section class="settings-section practice-section" aria-labelledby="practice-heading">
          <h2 id="practice-heading">练习偏好</h2>
          <div class="preference-row"><h3 class="pref-label">默认题数</h3><fieldset class="segmented"><legend class="visually-hidden">默认题数</legend><label v-for="n in PRACTICE_COUNT_OPTIONS" :key="n" class="segment" :class="{ 'is-active': preferenceStore.practiceCount === n }"><input type="radio" name="practice-count" :value="n" :checked="preferenceStore.practiceCount === n" @change="preferenceStore.setPracticeCount(n)" /><span>{{ n }} 题</span></label></fieldset></div>
          <div class="preference-row switch-row"><h3 class="pref-label">答对自动跳题</h3><button type="button" class="auto-advance-switch" role="switch" :aria-checked="preferenceStore.autoAdvance" aria-label="答对自动跳题" @click="preferenceStore.setAutoAdvance(!preferenceStore.autoAdvance)"><span aria-hidden="true" /></button></div>
          <div class="preference-row"><h3 class="pref-label">每日目标</h3><fieldset class="segmented"><legend class="visually-hidden">每日目标题数</legend><label v-for="n in DAILY_GOAL_OPTIONS" :key="n" class="segment" :class="{ 'is-active': preferenceStore.dailyGoal === n }"><input type="radio" name="daily-goal" :value="n" :checked="preferenceStore.dailyGoal === n" @change="preferenceStore.setDailyGoal(n)" /><span>{{ n }} 题</span></label></fieldset></div>
        </section>
        <section class="settings-section export-section" aria-labelledby="export-heading">
          <div class="section-heading"><h2 id="export-heading">数据导出</h2><span class="export-format">CSV 格式</span></div>
          <div class="export-row"><AppButton variant="secondary" :loading="exportingWrong" data-testid="export-wrong" @click="exportWrong"><Download :size="15" aria-hidden="true" />{{ wrongExportError ? '重试导出错题本' : '导出错题本' }}</AppButton><AppButton variant="secondary" :loading="exportingRecords" data-testid="export-records" @click="exportRecords"><Download :size="15" aria-hidden="true" />{{ recordExportError ? '重试导出答题记录' : '导出答题记录' }}</AppButton></div>
          <p v-if="wrongExportError" class="export-error" role="alert">{{ wrongExportError }}</p><p v-if="recordExportError" class="export-error" role="alert">{{ recordExportError }}</p>
        </section>
      </div>
      <aside class="reading-preview" aria-labelledby="preview-heading" data-testid="reading-preview">
        <article class="preview-paper">
          <svg v-for="corner in ['tl','tr','bl','br']" :key="corner" class="paper-corner" :class="`corner-${corner}`" width="34" height="34" viewBox="0 0 34 34" fill="none" aria-hidden="true"><path d="M2 32V12C2 5 5 2 12 2h20M8 32V14c0-4 2-6 6-6h18M2 20c6 0 6-6 6-6s6 0 6-6c0 0 6 0 6-6M3 9l7-6M9 3l-6 7" /></svg>
          <div class="paper-ornament" aria-hidden="true"><span /><svg width="22" height="16" viewBox="0 0 22 16" fill="none"><path d="M1 8 11 1 21 8 11 15Z M7 8l4-3 4 3-4 3Z" /></svg><span /></div>
          <header class="preview-header"><h2 id="preview-heading"><BookOpen :size="15" aria-hidden="true" />阅读预览</h2><output aria-label="预览显示大小">{{ Math.round(currentScale * 100) }}%</output></header>
          <h3 class="preview-title font-display">现代密码学的<br />基本思想</h3>
          <p class="preview-intro">现代密码学研究如何在不安全的信道上实现信息的机密性、完整性与可认证性。</p>
          <h4>密码学的核心目标</h4>
          <ul class="preview-goals"><li><strong>机密性</strong><span>只有授权方能够读取信息。</span></li><li><strong>完整性</strong><span>信息在传输中保持完整。</span></li><li><strong>可认证性</strong><span>确认信息来源的真实身份。</span></li></ul>
          <div class="paper-credit"><span>现代密码学</span><span>阅读样张</span></div>
          <footer class="preview-note"><Check :size="14" aria-hidden="true" />主题与字号会同步应用到此处</footer>
          <div class="paper-end" aria-hidden="true"><span /><svg width="12" height="12" viewBox="0 0 12 12" fill="none"><path d="m1 6 5-4 5 4-5 4Z" /></svg><span /></div>
        </article>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.preference-settings { background: var(--bg-surface); min-height: calc(100svh - 65px); }
.preference-layout { display: grid; grid-template-columns: minmax(0, 3fr) minmax(0, 2fr); min-height: inherit; }
.preference-controls { min-width: 0; padding: 34px 40px 48px; }
.settings-section { padding-block: 26px; border-bottom: 1px solid var(--border-200); }
.settings-section:first-child { padding-top: 0; }
.settings-section h2 { margin: 0; color: var(--text-900); font-size: 16px; line-height: 1.6; font-weight: 700; }
.appearance-section h2 { font-size: 20px; line-height: 1.4; }
.appearance-section { padding-bottom:21px; }
.section-heading { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.instant-status { display: inline-flex; align-items: center; gap: 7px; color: var(--primary-700); font-size: 12px; }
.instant-status::before { content: ''; width: 4px; height: 4px; border-radius: 50%; background: currentColor; }
.scale-value, .export-format { color: var(--text-500); font-size: 12px; line-height: 1.8; }
fieldset { min-width: 0; margin: 0; padding: 0; border: 0; }
.theme-options { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 18px; margin-top: 16px; }
.theme-option { position: relative; min-width: 0; cursor: pointer; }
.theme-screen { --mini-bg:#f6f9f7; --mini-rail:#edf3ef; --mini-ink:#7b9f8f; --mini-line:#cbdcd2; position: relative; display: block; aspect-ratio: 1.92; overflow: hidden; border: 1px solid var(--border-200); border-radius: 5px; background: var(--mini-bg); }
.theme-screen-dark { --mini-bg:#10241b; --mini-rail:#193527; --mini-ink:#63a88d; --mini-line:#345846; }
.theme-screen-system { background: linear-gradient(105deg,#f6f9f7 51%,#173326 51%); }
.theme-option.is-active .theme-screen { border-color: var(--primary-600); outline: 2px solid var(--primary-100); outline-offset: 1px; }
.theme-option:hover .theme-screen { border-color: var(--primary-500); }
.mini-top { display:flex; align-items:center; gap:3px; height:10px; padding-left:5px; border-bottom:1px solid var(--mini-line); }
.mini-top i { width:3px; height:3px; background:var(--mini-ink); border-radius:50%; opacity:.5; }
.mini-sidebar { position:absolute; top:10px; bottom:0; left:0; width:24%; padding:8px 4px; background:var(--mini-rail); border-right:1px solid var(--mini-line); }
.mini-sidebar i { display:block; height:3px; margin-bottom:4px; background:var(--mini-line); }
.mini-sidebar i:first-child { background:var(--mini-ink); }
.mini-content { position:absolute; left:32%; right:8%; top:28%; }
.mini-content i { display:block; height:4px; margin-bottom:6px; background:var(--mini-line); }
.mini-content i:first-child { width:65%; height:7px; background:var(--mini-ink); }
.mini-content i:last-child { height:21px; border:1px solid var(--mini-line); background:#fff; }
.theme-screen-dark .mini-content i:last-child { background:#1a392a; }
.theme-caption { display:flex; align-items:center; justify-content:space-between; gap:8px; padding-block:12px 2px; color:var(--text-700); font-size:13px; }
.theme-dot { width:13px; height:13px; border:1px solid var(--border-200); border-radius:50%; }
.theme-option.is-active .theme-dot { border:4px solid var(--primary-600); }
.theme-option.is-active .theme-caption { color:var(--primary-700); }
.theme-option input, .segment input { position:absolute; width:1px; height:1px; opacity:0; }
.theme-option:has(input:focus-visible), .segment:has(input:focus-visible) { outline:2px solid var(--primary-600); outline-offset:4px; }
.segmented { display:flex; flex-wrap:wrap; gap:2px; padding:3px; width:fit-content; border:1px solid var(--border-200); border-radius:8px; background:var(--bg-page); }
.segment { position:relative; display:inline-flex; justify-content:center; align-items:center; min-height:30px; padding:4px 10px; border:1px solid transparent; border-radius:5px; color:var(--text-700); font-size:12px; line-height:20px; white-space:nowrap; cursor:pointer; transition:background-color 160ms ease,color 160ms ease; }
.segment:hover { background:var(--primary-100); }
.segment.is-active { border-color:var(--border-200); background:var(--bg-surface); color:var(--primary-700); font-weight:600; box-shadow:0 1px 3px #173c3010; }
.font-options .segment { min-width:40px; }
.preference-row { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:14px; min-height:64px; }
.font-row { margin-top:8px; min-height:48px; }
.pref-label { margin:0; color:var(--text-900); font-size:14px; font-weight:500; }
.practice-section { padding-bottom:14px; }
.practice-section h2 { margin-bottom:4px; }
.practice-section .preference-row + .preference-row { border-top:1px solid var(--border-200); }
.auto-advance-switch { display:flex; align-items:center; justify-content:flex-end; flex-shrink:0; width:44px; height:34px; border-radius:6px; }
.auto-advance-switch span { position:relative; display:block; width:38px; height:22px; background:var(--text-500); border-radius:20px; }
.auto-advance-switch span::after { content:''; position:absolute; width:16px; height:16px; left:3px; top:3px; border-radius:50%; background:var(--bg-surface); transition:transform 160ms ease; }
.auto-advance-switch[aria-checked='true'] span { background:var(--primary-600); }
.auto-advance-switch[aria-checked='true'] span::after { transform:translateX(16px); }
.export-section { border-bottom:0; }
.export-row { display:flex; flex-wrap:wrap; gap:10px; margin-top:18px; }
.export-row :deep(.app-btn) { min-height:38px; height:auto; padding:9px 14px; border-radius:8px; font-size:13px; font-weight:500; }
.export-error { color:var(--danger-600); margin-top:10px; font-size:13px; }
.reading-preview { min-width:0; padding:30px; border-left:1px solid var(--border-200); background:var(--bg-page); }
.preview-paper { --paper-gold:var(--workspace-gold); position:relative; display:flex; flex-direction:column; width:100%; max-width:480px; min-height:664px; margin-inline:auto; padding:48px 28px 24px; border:1px solid var(--accent-500); border-radius:18px; background:linear-gradient(125deg,color-mix(in srgb,var(--accent-100) 30%,var(--bg-surface)),var(--bg-surface) 42%,var(--bg-page)); box-shadow:0 10px 24px -8px #4d402e35; }
.preview-paper::before { content:''; position:absolute; inset:7px; border:1px solid color-mix(in srgb,var(--accent-500) 65%,transparent); border-radius:11px; pointer-events:none; }
.paper-corner { position:absolute; color:var(--accent-500); stroke:currentColor; stroke-width:.65; pointer-events:none; }
.corner-tl { left:5px; top:5px; }.corner-tr { right:5px; top:5px; transform:rotate(90deg); }.corner-br { right:5px; bottom:5px; transform:rotate(180deg); }.corner-bl { left:5px; bottom:5px; transform:rotate(270deg); }
.paper-ornament, .paper-end { position:absolute; display:flex; align-items:center; justify-content:center; gap:6px; color:var(--accent-500); left:0; right:0; top:12px; }
.paper-ornament span { height:1px; width:32px; background:currentColor; }.paper-ornament svg, .paper-end svg { stroke:currentColor; stroke-width:.8; }
.preview-header { display:flex; align-items:center; justify-content:space-between; gap:12px; font-size:12px; }
.preview-header h2 { display:flex; align-items:center; gap:8px; color:var(--paper-gold); font-size:13px; font-weight:400; }.preview-header output { color:var(--text-500); }
.preview-title { margin:26px 0 18px; color:var(--text-900); font-size:26px; line-height:1.5; font-weight:600; letter-spacing:-.025em; }
.preview-intro { color:var(--text-700); font-size:14px; line-height:1.9; }
.preview-paper h4 { color:var(--text-900); font-size:14px; margin:24px 0 12px; }
.preview-goals li { display:flex; flex-direction:column; gap:4px; padding:12px 0; border-bottom:1px solid var(--border-200); font-size:13px; line-height:1.8; }.preview-goals li:last-child { border:0; }
.preview-goals strong { display:flex; align-items:center; gap:8px; color:var(--text-900); font-weight:600; }.preview-goals strong::before { content:''; width:5px; height:5px; background:var(--accent-500); transform:rotate(45deg); }
.preview-goals li > span { color:var(--text-500); }
.paper-credit { display:flex; justify-content:space-between; gap:16px; color:var(--text-500); font-size:11px; margin-top:auto; padding:24px 0 20px; }
.preview-note { display:flex; align-items:center; gap:7px; border-top:1px solid var(--border-200); padding-top:12px; color:var(--text-500); font-size:12px; }
.paper-end { top:auto; bottom:8px; gap:5px; }.paper-end span { height:1px; width:24px; background:currentColor; }
@media (max-width:1180px) { .preference-controls { padding:30px 24px; }.reading-preview { padding:26px 20px; }.theme-options { gap:10px; }.preview-paper { padding-inline:22px; }.segment { padding-inline:8px; } }
@media (max-width:960px) { .preference-layout { grid-template-columns:minmax(0,1fr); }.reading-preview { border-left:0; border-top:1px solid var(--border-200); }.preview-paper { max-width:520px; }.theme-screen { max-height:130px; }.preference-row { gap:12px; } }
@media (prefers-reduced-motion:reduce) { .segment, .auto-advance-switch span::after { transition:none; } }
</style>
