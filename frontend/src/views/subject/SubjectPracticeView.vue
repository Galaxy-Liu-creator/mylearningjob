<template>
  <div class="subject-practice-view">
    <div class="view-header">
      <h2 class="view-title">随机练习</h2>
      <p class="view-desc">随机选择题目进行练习，提升学习效果</p>
    </div>

    <el-empty description="随机练习功能开发中" :image-size="120">
      <template #description>
        <p>此功能正在开发中，敬请期待</p>
      </template>
    </el-empty>
  </div>
</template>

<script setup lang="ts">
import { useRoute } from 'vue-router'
import { computed } from 'vue'

const route = useRoute()
const subjectId = computed(() => Number(route.params.subjectId))
</script>

<style scoped>
.subject-practice-view {
  background: transparent;
  padding: 8px 0 0;
  min-height: 400px;
}

.view-header {
  padding-bottom: 16px;
  margin-bottom: 28px;
  border-bottom: 1px solid var(--border-200);
}

.view-title {
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 700;
  color: var(--text-900);
  margin: 0 0 6px 0;
}

.view-desc {
  font-size: 14px;
  color: var(--text-500);
  margin: 0;
}
</style>
