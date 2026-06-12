<script setup lang="ts">
export interface TimelineItem {
  time: string
  text: string
  tone?: 'default' | 'success' | 'danger' | 'gold'
}

defineProps<{ items: TimelineItem[] }>()
</script>

<template>
  <ul class="timeline">
    <li v-for="(item, i) in items" :key="i" class="timeline-item">
      <span class="timeline-dot" :class="`is-${item.tone ?? 'default'}`" aria-hidden="true" />
      <div class="timeline-body">
        <p class="timeline-time font-mono">{{ item.time }}</p>
        <p class="timeline-text">{{ item.text }}</p>
      </div>
    </li>
  </ul>
</template>

<style scoped>
.timeline {
  display: flex;
  flex-direction: column;
}

.timeline-item {
  position: relative;
  display: flex;
  gap: 14px;
  padding-bottom: 22px;
}

.timeline-item:last-child {
  padding-bottom: 0;
}

.timeline-item:not(:last-child)::before {
  content: '';
  position: absolute;
  left: 5px;
  top: 16px;
  bottom: 2px;
  width: 1.5px;
  background: var(--border-200);
}

.timeline-dot {
  width: 11px;
  height: 11px;
  flex-shrink: 0;
  margin-top: 5px;
  border-radius: 50%;
  background: var(--primary-500);
}

.timeline-dot.is-success { background: var(--success-600); }
.timeline-dot.is-danger { background: var(--danger-600); }
.timeline-dot.is-gold { background: var(--accent-500); }

.timeline-time {
  font-size: 12px;
  color: var(--text-500);
  margin-bottom: 2px;
}

.timeline-text {
  font-size: 14px;
  line-height: 22px;
  color: var(--text-700);
}
</style>
