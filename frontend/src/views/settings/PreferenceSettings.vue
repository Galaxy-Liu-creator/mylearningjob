<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, Monitor, Moon, Sun } from 'lucide-vue-next'
import * as studyApi from '@/api/study'
import AppButton from '@/components/AppButton.vue'
import {
  usePreferenceStore,
  FONT_SCALE_MAP,
  PRACTICE_COUNT_OPTIONS,
  DAILY_GOAL_OPTIONS,
} from '@/stores/preference'
import type { FontScale, ThemePreference } from '@/stores/preference'

const preferenceStore = usePreferenceStore()

const themeOptions: Array<{ value: ThemePreference; label: string; icon: typeof Sun }> = [
  { value: 'system', label: '跟随系统', icon: Monitor },
  { value: 'light', label: '日间', icon: Sun },
  { value: 'dark', label: '夜间', icon: Moon },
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

function downloadCsv(filename: string, header: string[], rows: string[][]) {
  const escape = (v: string) => `"${v.replace(/"/g, '""')}"`
  const content = [header, ...rows].map((r) => r.map(escape).join(',')).join('\r\n')
  const blob = new Blob(['﻿' + content], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}

const exportingWrong = ref(false)
const exportingRecords = ref(false)

async function exportWrong() {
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
    // 拦截器已 Toast
  } finally {
    exportingWrong.value = false
  }
}

async function exportRecords() {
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
    // 拦截器已 Toast
  } finally {
    exportingRecords.value = false
  }
}
</script>

<template>
  <div class="preference-settings">
    <header class="page-head">
      <h1 class="page-title font-display">偏好设置</h1>
      <p class="page-sub">显示、练习与数据偏好，仅保存在本设备浏览器中。</p>
    </header>

    <!-- 主题外观 -->
    <section class="settings-section" aria-label="主题外观">
      <h2 class="sec-title">主题外观</h2>
      <div class="segmented" role="radiogroup" aria-label="主题外观">
        <button
          v-for="opt in themeOptions"
          :key="opt.value"
          type="button"
          class="segment"
          :class="{ 'is-active': preferenceStore.theme === opt.value }"
          role="radio"
          :aria-checked="preferenceStore.theme === opt.value"
          @click="preferenceStore.setTheme(opt.value)"
        >
          <component :is="opt.icon" :size="15" :stroke-width="1.75" aria-hidden="true" />
          {{ opt.label }}
        </button>
      </div>
      <p class="pref-hint">
        "跟随系统"随操作系统的日/夜设置自动切换；顶栏的日/夜按钮点按后将覆盖为固定主题。
      </p>
    </section>

    <!-- 字体大小 -->
    <section class="settings-section" aria-label="字体大小">
      <h2 class="sec-title">字体大小</h2>
      <div class="segmented" role="radiogroup" aria-label="字体大小">
        <button
          v-for="opt in fontOptions"
          :key="opt.value"
          type="button"
          class="segment"
          :class="{ 'is-active': preferenceStore.fontScale === opt.value }"
          role="radio"
          :aria-checked="preferenceStore.fontScale === opt.value"
          @click="preferenceStore.setFontScale(opt.value)"
        >
          {{ opt.label }}
        </button>
      </div>
      <p class="pref-hint">影响整站的整体显示大小（文字、图标与间距同步缩放），当前 {{ Math.round(currentScale * 100) }}%。</p>

      <div class="preview-box" aria-label="字号预览">
        <p class="preview-title font-display">学而不思则罔，思而不学则殆。</p>
        <p class="preview-body">
          这是一段预览文字。调整字体大小后，全站内容会以相同比例缩放显示，与您当前看到的效果一致。
        </p>
      </div>
    </section>

    <!-- 练习偏好 -->
    <section class="settings-section" aria-label="练习偏好">
      <h2 class="sec-title">练习偏好</h2>

      <div class="pref-group">
        <h3 class="pref-label">默认题数</h3>
        <div class="segmented" role="radiogroup" aria-label="默认题数">
          <button
            v-for="n in PRACTICE_COUNT_OPTIONS"
            :key="n"
            type="button"
            class="segment"
            :class="{ 'is-active': preferenceStore.practiceCount === n }"
            role="radio"
            :aria-checked="preferenceStore.practiceCount === n"
            @click="preferenceStore.setPracticeCount(n)"
          >
            {{ n }} 题
          </button>
        </div>
        <p class="pref-hint">学科随机练习开始时默认抽取的题目数量。</p>
      </div>

      <div class="pref-group">
        <div class="switch-row">
          <div>
            <h3 class="pref-label">答对自动跳题</h3>
            <p class="pref-hint no-top">保存后若判定正确，自动进入下一题，减少手动点击。</p>
          </div>
          <el-switch
            :model-value="preferenceStore.autoAdvance"
            aria-label="答对自动跳题"
            @update:model-value="(v: string | number | boolean) => preferenceStore.setAutoAdvance(Boolean(v))"
          />
        </div>
      </div>
    </section>

    <!-- 每日目标 -->
    <section class="settings-section" aria-label="每日目标">
      <h2 class="sec-title">每日目标</h2>
      <div class="segmented" role="radiogroup" aria-label="每日目标题数">
        <button
          v-for="n in DAILY_GOAL_OPTIONS"
          :key="n"
          type="button"
          class="segment"
          :class="{ 'is-active': preferenceStore.dailyGoal === n }"
          role="radio"
          :aria-checked="preferenceStore.dailyGoal === n"
          @click="preferenceStore.setDailyGoal(n)"
        >
          {{ n }} 题
        </button>
      </div>
      <p class="pref-hint">学习总览页将展示"今日已答 / 目标"进度。</p>
    </section>

    <!-- 数据导出 -->
    <section class="settings-section is-last" aria-label="数据导出">
      <h2 class="sec-title">数据导出</h2>
      <p class="sec-sub">导出为 CSV 文件（UTF-8），可直接用 Excel 打开。</p>
      <div class="export-row">
        <AppButton variant="secondary" :loading="exportingWrong" @click="exportWrong">
          <Download :size="15" :stroke-width="1.75" aria-hidden="true" /> 导出错题本
        </AppButton>
        <AppButton variant="secondary" :loading="exportingRecords" @click="exportRecords">
          <Download :size="15" :stroke-width="1.75" aria-hidden="true" /> 导出答题记录
        </AppButton>
      </div>
    </section>
  </div>
</template>

<style scoped>
.page-head { margin-bottom: 28px; }
.page-title { font-size: 26px; font-weight: 900; color: var(--text-900); }
.page-sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }

.settings-section {
  padding: 28px 0;
  border-bottom: 1px solid var(--border-200);
}

.settings-section:first-of-type { padding-top: 0; }
.settings-section.is-last { border-bottom: none; }

.sec-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-900);
  margin-bottom: 16px;
}

.sec-sub {
  margin: -8px 0 16px;
  font-size: 13px;
  color: var(--text-500);
}

.pref-group { margin-top: 20px; }
.pref-group:first-of-type { margin-top: 0; }

.pref-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-900);
  margin-bottom: 10px;
}

.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  max-width: 480px;
}

.switch-row .pref-label { margin-bottom: 4px; }

.segmented {
  display: inline-flex;
  padding: 3px;
  gap: 2px;
  border: 1px solid var(--border-200);
  border-radius: var(--radius-md);
  background: var(--bg-surface);
}

.segment {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 16px;
  border-radius: var(--radius-sm);
  font-size: 13px;
  color: var(--text-700);
  transition: all var(--dur-fast) var(--ease-out);
}

.segment:hover:not(.is-active) { background: var(--primary-50); }

.segment.is-active {
  background: var(--primary-600);
  color: #fff;
  font-weight: 500;
}

.pref-hint {
  margin-top: 10px;
  font-size: 12px;
  color: var(--text-500);
}

.pref-hint.no-top { margin-top: 0; }

.preview-box {
  margin-top: 16px;
  padding: 20px;
  border: 1px dashed var(--border-200);
  border-radius: var(--radius-md);
  max-width: 480px;
}

.preview-title {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-900);
  margin-bottom: 8px;
}

.preview-body {
  font-size: 14px;
  line-height: 24px;
  color: var(--text-700);
}

.export-row {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}
</style>
