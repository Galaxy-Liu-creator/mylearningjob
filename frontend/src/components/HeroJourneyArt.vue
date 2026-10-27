<script setup lang="ts">
import { ref } from 'vue'
import { ChartNoAxesCombined, GraduationCap, NotebookPen } from 'lucide-vue-next'
import { useAmbientMotion } from '@/composables/useAmbientMotion'

const root = ref<HTMLElement | null>(null)
const { motionActive } = useAmbientMotion(root)
const branches = [
  { name: 'study', path: 'M 520 578 C 477 511 484 481 524 440 S 574 355 550 296 S 530 215 545 155' },
  { name: 'practice', path: 'M 520 578 C 477 511 484 481 524 440 S 428 393 385 300' },
  { name: 'growth', path: 'M 520 578 C 477 511 484 481 524 440 S 653 399 690 300' },
]
const nodes = [
  { name: 'study', icon: GraduationCap, title: '系统学习', detail: '构建完整知识体系' },
  { name: 'practice', icon: NotebookPen, title: '针对性练习', detail: '巩固知识与应用' },
  { name: 'growth', icon: ChartNoAxesCombined, title: '持续进步', detail: '看见每一次成长' },
]
</script>

<template>
  <div ref="root" class="journey-art" :class="{ 'is-active': motionActive }" aria-hidden="true">
    <div class="journey-canvas">
      <img class="journey-landscape" src="/entry-art/learning-journey.png" alt="" width="1536" height="1024" fetchpriority="high" />
      <svg class="journey-streams" viewBox="0 0 1000 670" fill="none" preserveAspectRatio="none">
        <g v-for="branch in branches" :key="branch.name" :class="`journey-branch--${branch.name}`">
          <path class="stream-underlay" :d="branch.path" />
          <path class="stream-thread" :d="branch.path" />
          <path class="stream-light" :d="branch.path" pathLength="100" />
        </g>
      </svg>
      <div v-for="node in nodes" :key="node.name" class="journey-node" :class="`journey-node--${node.name}`">
        <span class="node-orbit" />
        <component :is="node.icon" class="node-icon" :size="31" :stroke-width="1.6" />
        <strong>{{ node.title }}</strong>
        <span class="node-detail">{{ node.detail }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.journey-art { container-type: inline-size; pointer-events: none; }
.journey-canvas { position: absolute; inset: 0; }
.journey-landscape { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: fill; }
.journey-streams { position: absolute; inset: 0; width: 100%; height: 100%; overflow: visible; }
.stream-underlay { stroke: #fff9e9; stroke-width: 9; opacity: .65; }
.stream-thread { stroke: #7fae9e; stroke-width: 1.5; opacity: .7; }
.stream-light { stroke: #d3ab62; stroke-width: 3; stroke-linecap: round; stroke-dasharray: 9 91; animation: journey-flow 5.5s linear infinite; animation-play-state: paused; }
.journey-branch--practice .stream-light { stroke: #409987; animation-delay: -1.8s; }
.journey-branch--growth .stream-light { stroke: #c5a05b; animation-delay: -3.6s; }
.journey-node { position: absolute; z-index: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 5px; width: clamp(112px, 16cqw, 142px); aspect-ratio: 1; padding: 13px 8px; transform: translate(-50%, -50%); border: 1px solid #b9d4cb; border-radius: 50%; background: color-mix(in srgb, var(--bg-surface) 94%, transparent); color: var(--primary-700); box-shadow: 0 4px 24px #174a3c0a; text-align: center; }
.journey-node--study { left: 54.5%; top: 23.13%; }
.journey-node--practice { left: 38.5%; top: 44.78%; }
.journey-node--growth { left: 69%; top: 44.78%; }
.node-orbit { position: absolute; inset: -4px; border: 2px solid transparent; border-top-color: #d3ad65; border-right-color: #6fbaa3; border-radius: 50%; animation: node-orbit 8s linear infinite; animation-play-state: paused; }
.journey-node--practice .node-orbit { animation-delay: -2.6s; }
.journey-node--growth .node-orbit { animation-delay: -5.3s; }
.node-icon { flex-shrink: 0; }
.journey-node strong { color: var(--text-900); font-size: clamp(13px, 1.8cqw, 16px); font-weight: 650; line-height: 1.7; }
.node-detail { color: var(--text-500); font-size: clamp(10px, 1.4cqw, 12px); line-height: 1.6; white-space: nowrap; }
.is-active .stream-light, .is-active .node-orbit { animation-play-state: running; }
html.dark .journey-landscape { opacity: .68; }
html.dark .stream-underlay { opacity: .16; }
html.dark .stream-thread { stroke: #91c4b3; opacity: .8; }
html.dark .stream-light { stroke: #edca8a; }
html.dark .journey-node { border-color: #355b51; }
@keyframes journey-flow { from { stroke-dashoffset: 100; } to { stroke-dashoffset: 0; } }
@keyframes node-orbit { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) {
  .stream-light, .node-orbit { animation: none; }
  .stream-light { stroke-dasharray: none; opacity: .55; stroke-width: 1.5; }
}
</style>
