<template>
  <div class="subject-records-view">
    <div class="view-header">
      <h2 class="view-title">学习记录</h2>
      <p class="view-desc">查看本学科的学习历史和进度</p>
    </div>

    <el-empty description="学习记录功能开发中" :image-size="120">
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
.subject-records-view {
  background: white;
  border-radius: 12px;
  padding: 32px;
  min-height: 400px;
}

.view-header {
  margin-bottom: 32px;
}

.view-title {
  font-size: 24px;
  font-weight: 700;
  color: #1f2937;
  margin: 0 0 8px 0;
}

.view-desc {
  font-size: 14px;
  color: #6b7280;
  margin: 0;
}
</style>
