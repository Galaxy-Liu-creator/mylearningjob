<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Check, Download } from 'lucide-vue-next'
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

const themeOptions: Array<{ value: ThemePreference; label: string }> = [
  { value: 'light', label: '浅色模式' },
  { value: 'dark', label: '深色模式' },
  { value: 'system', label: '跟随系统' },
]

const fontOptions: Array<{ value: FontScale; label: string }> = [
  { value: 's', label: '小' },
  { value: 'm', label: '标准' },
  { value: 'l', label: '大' },
  { value: 'xl', label: '特大' },
]

const currentScale = computed(() => FONT_SCALE_MAP[preferenceStore.fontScale])
const currentFontLabel = computed(() => fontOptions.find((option) => option.value === preferenceStore.fontScale)?.label ?? '标准')
const dailyGroupCount = computed(() => Math.max(1, Math.ceil(preferenceStore.dailyGoal / preferenceStore.practiceCount)))
const autoAdvanceHint = computed(() =>
  preferenceStore.autoAdvance ? '已开启，答对后立即跳转下一题' : '已关闭，提交后停留解析页',
)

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

    <div class="preference-stream">
      <!-- ==================== 外观与显示 ==================== -->
      <section class="pref-section" aria-labelledby="theme-heading">
        <div class="section-heading">
          <h2 id="theme-heading">外观与显示</h2>
          <span class="instant-status">即时生效</span>
        </div>

        <div class="pref-card appearance-card">
          <fieldset class="theme-options">
            <legend class="visually-hidden">外观主题</legend>
            <label
              v-for="opt in themeOptions"
              :key="opt.value"
              class="theme-option"
              :class="{ 'is-active': preferenceStore.theme === opt.value }"
            >
              <input
                type="radio"
                name="theme"
                :value="opt.value"
                :checked="preferenceStore.theme === opt.value"
                @change="preferenceStore.setTheme(opt.value)"
              />
              <span class="mini-ui" :class="`mini-ui-${opt.value}`" aria-hidden="true">
                <span class="mini-ui-half" :class="{ 'mini-ui-dark-layer': opt.value === 'dark' }">
                  <span class="mini-bar-top">
                    <span class="mini-dots"><i /><i /><i /></span>
                    <span class="mini-pill-top" />
                  </span>
                  <span class="mini-rail"><i class="active" /><i /><i /></span>
                  <span class="mini-stage">
                    <span class="mini-h" />
                    <span class="mini-l1" />
                    <span class="mini-l2" />
                    <span class="mini-cta" />
                  </span>
                </span>
                <span v-if="opt.value === 'system'" class="mini-ui-half mini-ui-dark-layer">
                  <span class="mini-bar-top">
                    <span class="mini-dots"><i /><i /><i /></span>
                    <span class="mini-pill-top" />
                  </span>
                  <span class="mini-rail"><i class="active" /><i /><i /></span>
                  <span class="mini-stage">
                    <span class="mini-h" />
                    <span class="mini-l1" />
                    <span class="mini-l2" />
                    <span class="mini-cta" />
                  </span>
                </span>
              </span>
              <span class="theme-meta-row">
                <span class="theme-name">{{ opt.label }}</span>
                <span class="theme-check" aria-hidden="true">
                  <Check :size="10" :stroke-width="3" />
                </span>
              </span>
            </label>
          </fieldset>

          <div class="scale-specimen-strip">
            <div class="scale-control">
              <h3 id="font-heading" class="pref-label">显示大小</h3>
              <output class="scale-value" aria-live="polite">{{ currentFontLabel }} · {{ Math.round(currentScale * 100) }}%</output>
              <fieldset class="segmented" aria-labelledby="font-heading">
                <label
                  v-for="opt in fontOptions"
                  :key="opt.value"
                  class="segment"
                  :class="{ 'is-active': preferenceStore.fontScale === opt.value }"
                >
                  <input
                    type="radio"
                    name="font-scale"
                    :value="opt.value"
                    :checked="preferenceStore.fontScale === opt.value"
                    @change="preferenceStore.setFontScale(opt.value)"
                  />
                  <span>{{ opt.label }}</span>
                </label>
              </fieldset>
            </div>

            <div class="specimen-box" aria-label="实时排版示例">
              <h4 class="specimen-title font-display">现代密码学的基本思想</h4>
              <p class="specimen-copy">在不安全信道中保障机密性与完整性，确保讲义公式与题干阅读舒适。</p>
              <code class="specimen-formula">c ≡ m^e (mod n)</code>
            </div>
          </div>
        </div>
      </section>

      <!-- ==================== 练习偏好 ==================== -->
      <section class="pref-section" aria-labelledby="practice-heading">
        <div class="section-heading">
          <h2 id="practice-heading">练习偏好</h2>
        </div>

        <div class="pref-card rows-card">
          <div class="kv-row">
            <div class="kv-copy">
              <h3 class="pref-label">默认题数</h3>
              <p class="kv-hint">进入随机练习或章节巩固时的初始抽取题量</p>
            </div>
            <fieldset class="segmented">
              <legend class="visually-hidden">默认题数</legend>
              <label
                v-for="n in PRACTICE_COUNT_OPTIONS"
                :key="n"
                class="segment"
                :class="{ 'is-active': preferenceStore.practiceCount === n }"
              >
                <input
                  type="radio"
                  name="practice-count"
                  :value="n"
                  :checked="preferenceStore.practiceCount === n"
                  @change="preferenceStore.setPracticeCount(n)"
                />
                <span>{{ n }} 题</span>
              </label>
            </fieldset>
          </div>

          <hr class="row-divider" />

          <div class="kv-row">
            <div class="kv-copy">
              <h3 class="pref-label">答对自动跳题</h3>
              <p class="kv-hint">{{ autoAdvanceHint }}</p>
            </div>
            <button
              type="button"
              class="auto-advance-switch"
              role="switch"
              :aria-checked="preferenceStore.autoAdvance"
              aria-label="答对自动跳题"
              @click="preferenceStore.setAutoAdvance(!preferenceStore.autoAdvance)"
            >
              <span class="switch-thumb" aria-hidden="true" />
            </button>
          </div>

          <hr class="row-divider" />

          <div class="kv-row">
            <div class="kv-copy">
              <h3 class="pref-label">每日目标</h3>
              <p class="kv-hint">按当前默认 {{ preferenceStore.practiceCount }} 题，每天约完成 {{ dailyGroupCount }} 组即可达标</p>
            </div>
            <fieldset class="segmented">
              <legend class="visually-hidden">每日目标题数</legend>
              <label
                v-for="n in DAILY_GOAL_OPTIONS"
                :key="n"
                class="segment"
                :class="{ 'is-active': preferenceStore.dailyGoal === n }"
              >
                <input
                  type="radio"
                  name="daily-goal"
                  :value="n"
                  :checked="preferenceStore.dailyGoal === n"
                  @change="preferenceStore.setDailyGoal(n)"
                />
                <span>{{ n }} 题</span>
              </label>
            </fieldset>
          </div>
        </div>
      </section>

      <!-- ==================== 数据导出 ==================== -->
      <section class="pref-section" aria-labelledby="export-heading">
        <div class="section-heading">
          <h2 id="export-heading">数据导出</h2>
          <span class="export-format">CSV 格式</span>
        </div>

        <div class="export-cards">
          <article class="pref-card export-card">
            <div class="export-card-copy">
              <h3>错题本导出</h3>
              <p>导出题目、题型、所属章节、错误次数与当前攻克状态。</p>
            </div>
            <div class="export-card-action">
              <AppButton
                variant="secondary"
                :loading="exportingWrong"
                data-testid="export-wrong"
                @click="exportWrong"
              >
                <Download :size="15" aria-hidden="true" />
                {{ wrongExportError ? '重试导出错题本' : '导出错题本' }}
              </AppButton>
              <p v-if="wrongExportError" class="export-error" role="alert">{{ wrongExportError }}</p>
            </div>
          </article>

          <article class="pref-card export-card">
            <div class="export-card-copy">
              <h3>答题记录导出</h3>
              <p>导出完整题干、个人作答、正确判定、用时（秒）与作答时间。</p>
            </div>
            <div class="export-card-action">
              <AppButton
                variant="secondary"
                :loading="exportingRecords"
                data-testid="export-records"
                @click="exportRecords"
              >
                <Download :size="15" aria-hidden="true" />
                {{ recordExportError ? '重试导出答题记录' : '导出答题记录' }}
              </AppButton>
              <p v-if="recordExportError" class="export-error" role="alert">{{ recordExportError }}</p>
            </div>
          </article>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.preference-settings {
  --seg-active-bg: var(--bg-surface);
  --seg-active-border: var(--border-200);
  --seg-active-color: var(--text-900);
  --seg-active-shadow: var(--shadow-pill);
  --switch-off-bg: #D4D4D8;
  min-width: 0;
}

html.dark .preference-settings {
  --seg-active-bg: #27272F;
  --seg-active-border: rgba(255, 255, 255, 0.14);
  --seg-active-color: var(--text-900);
  --seg-active-shadow: 0 1px 4px rgba(0, 0, 0, 0.45);
  --switch-off-bg: #3A3A44;
}

.preference-stream {
  width: 100%;
  max-width: 860px;
  margin-inline: auto;
  display: flex;
  flex-direction: column;
  gap: 28px;
}

.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.section-heading h2 {
  margin: 0;
  color: var(--text-900);
  font-size: 15px;
  font-weight: 700;
  line-height: 1.5;
}

.instant-status {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: var(--jade-700);
  font-size: 12px;
  font-weight: 500;
}

.instant-status::before {
  content: '';
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.export-format {
  color: var(--text-500);
  font-size: 12px;
  line-height: 1.6;
}

.pref-card {
  min-width: 0;
  border: 1px solid var(--workspace-card-border, var(--border-200));
  border-radius: 12px;
  background: var(--workspace-card-fill, var(--bg-surface));
  box-shadow: var(--workspace-card-shadow, var(--shadow-card));
}

.appearance-card {
  padding: 24px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

fieldset {
  min-width: 0;
  margin: 0;
  padding: 0;
  border: 0;
}

.theme-options {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.theme-option {
  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 10px;
  border-radius: 11px;
  border: 1px solid var(--border-200);
  background: var(--surface-sunken);
  cursor: pointer;
  transition: border-color 160ms ease, background-color 160ms ease, box-shadow 160ms ease, transform 160ms cubic-bezier(.22, 1, .36, 1);
}

.theme-option:hover {
  border-color: var(--primary-500);
  transform: translateY(-1px);
}

.theme-option.is-active {
  border-color: var(--primary-600);
  background: var(--bg-surface);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--primary-600) 18%, transparent), 0 6px 18px -10px rgba(15, 23, 21, 0.16);
}

.theme-option input,
.segment input {
  position: absolute;
  width: 1px;
  height: 1px;
  opacity: 0;
  pointer-events: none;
}

.theme-option:has(input:focus-visible),
.segment:has(input:focus-visible) {
  outline: 2px solid var(--primary-600);
  outline-offset: 2px;
}

.mini-ui {
  position: relative;
  display: block;
  width: 100%;
  aspect-ratio: 16 / 9.5;
  border-radius: 7px;
  overflow: hidden;
  background: #F8F8FA;
  box-shadow: inset 0 0 0 1px rgba(9, 9, 11, 0.08);
}

.mini-ui-half {
  position: absolute;
  inset: 0;
}

.mini-ui-dark-layer {
  background: #0E0E11;
}

.mini-ui-system .mini-ui-dark-layer {
  clip-path: polygon(54% 0, 100% 0, 100% 100%, 42% 100%);
}

.mini-bar-top {
  height: 11px;
  padding: 0 6px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid #E4E4E7;
  background: #FFFFFF;
}

.mini-ui-dark-layer .mini-bar-top {
  background: #141418;
  border-bottom-color: #2A2A32;
}

.mini-dots {
  display: flex;
  gap: 2.5px;
}

.mini-dots i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: #A1A1AA;
}

.mini-ui-dark-layer .mini-dots i {
  background: #52525B;
}

.mini-pill-top {
  width: 14px;
  height: 3px;
  border-radius: 999px;
  background: #E4E4E7;
}

.mini-ui-dark-layer .mini-pill-top {
  background: #27272F;
}

.mini-rail {
  position: absolute;
  top: 11px;
  bottom: 0;
  left: 0;
  width: 23%;
  padding: 7px 5px;
  background: #EFEFF2;
  border-right: 1px solid #E4E4E7;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.mini-ui-dark-layer .mini-rail {
  background: #070709;
  border-right-color: #26262E;
}

.mini-rail i {
  height: 3px;
  border-radius: 2px;
  background: #D4D4D8;
}

.mini-rail i.active {
  background: #0D7A6E;
  width: 88%;
}

.mini-ui-dark-layer .mini-rail i {
  background: #3F3F46;
}

.mini-ui-dark-layer .mini-rail i.active {
  background: #2DD4BF;
}

.mini-stage {
  position: absolute;
  top: 16px;
  left: 28%;
  right: 8%;
  bottom: 8px;
  padding: 7px 8px;
  border-radius: 5px;
  background: #FFFFFF;
  box-shadow: inset 0 0 0 1px #E4E4E7;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.mini-ui-dark-layer .mini-stage {
  background: #16161B;
  box-shadow: inset 0 0 0 1px #2A2A32;
}

.mini-h {
  width: 58%;
  height: 5px;
  border-radius: 2px;
  background: #09090B;
  opacity: 0.84;
}

.mini-ui-dark-layer .mini-h {
  background: #FAFAFA;
  opacity: 0.88;
}

.mini-l1 {
  width: 92%;
  height: 3px;
  border-radius: 2px;
  background: #D4D4D8;
}

.mini-l2 {
  width: 76%;
  height: 3px;
  border-radius: 2px;
  background: #E4E4E7;
}

.mini-ui-dark-layer .mini-l1 {
  background: #3F3F46;
}

.mini-ui-dark-layer .mini-l2 {
  background: #2A2A32;
}

.mini-cta {
  margin-top: auto;
  width: 28px;
  height: 6px;
  border-radius: 3px;
  background: #18181B;
}

.mini-ui-dark-layer .mini-cta {
  background: #FAFAFA;
}

.theme-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 4px 2px;
}

.theme-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-900);
}

.theme-option.is-active .theme-name {
  color: var(--primary-700);
}

.theme-check {
  width: 16px;
  height: 16px;
  border-radius: 50%;
  border: 1.5px solid var(--border-200);
  display: grid;
  place-items: center;
  color: var(--btn-primary-fg);
  transition: background-color 150ms ease, border-color 150ms ease;
}

.theme-option.is-active .theme-check {
  background: var(--primary-600);
  border-color: var(--primary-600);
}

.theme-option:not(.is-active) .theme-check svg {
  opacity: 0;
}

/* ==================== 显示大小 + 内嵌样张 ==================== */
.scale-specimen-strip {
  padding: 18px 20px;
  border-radius: 10px;
  background: var(--surface-sunken);
  display: grid;
  grid-template-columns: minmax(0, 235px) minmax(0, 1fr);
  gap: 20px;
  align-items: center;
}

.pref-label {
  margin: 0;
  color: var(--text-900);
  font-size: 14px;
  font-weight: 600;
  line-height: 1.45;
}

.scale-value {
  display: block;
  margin-top: 4px;
  margin-bottom: 10px;
  color: var(--primary-700);
  font-size: 12px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.segmented {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 2px;
  padding: 3px;
  width: fit-content;
  border: 1px solid var(--border-200);
  border-radius: 9px;
  background: var(--surface-sunken);
}

.scale-control .segmented {
  background: var(--bg-surface);
}

.segment {
  position: relative;
  display: inline-flex;
  justify-content: center;
  align-items: center;
  min-height: 32px;
  padding: 5px 12px;
  border: 1px solid transparent;
  border-radius: 6px;
  color: var(--text-700);
  font-size: 13px;
  line-height: 20px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 160ms ease, color 160ms ease, border-color 160ms ease, box-shadow 160ms ease;
}

.segment:hover:not(.is-active) {
  color: var(--text-900);
  background: color-mix(in srgb, var(--primary-100) 45%, transparent);
}

.segment.is-active {
  border-color: var(--seg-active-border);
  background: var(--seg-active-bg);
  color: var(--seg-active-color);
  font-weight: 600;
  box-shadow: var(--seg-active-shadow);
}

.specimen-box {
  padding-left: 20px;
  border-left: 1px solid var(--border-200);
  min-width: 0;
}

.specimen-title {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  line-height: 1.45;
  color: var(--text-900);
}

.specimen-copy {
  margin-top: 4px;
  font-size: 13px;
  line-height: 1.65;
  color: var(--text-700);
}

.specimen-formula {
  display: inline-block;
  margin-top: 8px;
  padding: 3px 9px;
  border-radius: 5px;
  background: var(--primary-100);
  color: var(--primary-700);
  font-family: var(--font-mono);
  font-size: 12px;
}

/* ==================== 练习偏好键值行 ==================== */
.rows-card {
  padding: 12px 24px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.kv-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px 16px;
  padding: 6px 0;
}

.kv-hint {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-500);
  line-height: 1.5;
  font-variant-numeric: tabular-nums;
}

.row-divider {
  border: 0;
  height: 1px;
  background: var(--border-100);
  margin: 0;
}

.auto-advance-switch {
  position: relative;
  display: inline-flex;
  align-items: center;
  width: 46px;
  height: 26px;
  padding: 3px;
  border-radius: 999px;
  background: var(--switch-off-bg);
  flex-shrink: 0;
  transition: background-color 160ms cubic-bezier(.22, 1, .36, 1);
}

.auto-advance-switch[aria-checked='true'] {
  background: var(--jade-600);
}

.switch-thumb {
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #ffffff;
  box-shadow: 0 1px 3px rgba(9, 9, 11, 0.28);
  transform: translateX(0);
  transition: transform 160ms cubic-bezier(.22, 1, .36, 1);
}

.auto-advance-switch[aria-checked='true'] .switch-thumb {
  transform: translateX(20px);
}

.auto-advance-switch:focus-visible {
  outline: 2px solid var(--primary-600);
  outline-offset: 3px;
}

/* ==================== 数据导出卡片 ==================== */
.export-cards {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.export-card {
  padding: 20px 22px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 14px;
}

.export-card-copy h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  color: var(--text-900);
}

.export-card-copy p {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--text-500);
}

.export-card-action :deep(.app-btn) {
  min-height: 38px;
  height: auto;
  padding: 8px 15px;
  border-radius: 9px;
  font-size: 13px;
  font-weight: 600;
}

.export-error {
  margin-top: 10px;
  font-size: 12px;
  color: var(--danger-600);
  line-height: 1.5;
}

@media (max-width: 880px) {
  .scale-specimen-strip,
  .export-cards {
    grid-template-columns: minmax(0, 1fr);
  }

  .specimen-box {
    padding-left: 0;
    padding-top: 14px;
    border-left: 0;
    border-top: 1px solid var(--border-200);
  }
}

@media (max-width: 700px) {
  .theme-options {
    grid-template-columns: minmax(0, 1fr);
  }

  .kv-row {
    grid-template-columns: minmax(0, 1fr);
    align-items: start;
  }
}

@media (prefers-reduced-motion: reduce) {
  .theme-option,
  .theme-check,
  .segment,
  .auto-advance-switch,
  .switch-thumb {
    transition: none;
  }
}
</style>
