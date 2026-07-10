<script setup lang="ts">
import { computed } from 'vue'
import { Monitor, Moon, Sun } from 'lucide-vue-next'
import { usePreferenceStore, FONT_SCALE_MAP } from '@/stores/preference'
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
</script>

<template>
  <section aria-label="偏好设置">
    <header class="section-head">
      <h2 class="section-title">偏好设置</h2>
      <p class="section-sub">主题与显示大小仅保存在本设备浏览器中。</p>
    </header>

    <div class="pref-group">
      <h3 class="pref-label">主题外观</h3>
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
    </div>

    <div class="pref-group">
      <h3 class="pref-label">字体大小</h3>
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
    </div>
  </section>
</template>

<style scoped>
.section-head {
  padding-bottom: 16px;
  margin-bottom: 24px;
  border-bottom: 1px solid var(--border-200);
}

.section-title {
  font-family: var(--font-display);
  font-size: 20px;
  font-weight: 700;
  color: var(--text-900);
}

.section-sub {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-500);
}

.pref-group { margin-bottom: 32px; }
.pref-group:last-child { margin-bottom: 0; }

.pref-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-900);
  margin-bottom: 12px;
}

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
</style>
