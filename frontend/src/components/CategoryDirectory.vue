<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { TreeInstance } from 'element-plus'
import { ChevronRight, Folder, FolderOpen } from 'lucide-vue-next'

interface DirectoryNode { key: string; name: string; questionCount: number; children: DirectoryNode[] }
const props = defineProps<{ nodes: DirectoryNode[]; currentKey: string | null; query: string; label: string }>()
const emit = defineEmits<{ select: [key: string] }>()
const tree = ref<TreeInstance>()
const query = computed(() => props.query.trim().toLocaleLowerCase())
const matches = (value: string, node: DirectoryNode) => !value || node.name.toLocaleLowerCase().includes(value)
const hasMatches = computed(() => {
  const any = (nodes: DirectoryNode[]): boolean => nodes.some(node => matches(query.value, node) || any(node.children))
  return any(props.nodes)
})
function sync() {
  tree.value?.filter(query.value)
  tree.value?.setCurrentKey(props.currentKey && tree.value.getNode(props.currentKey) ? props.currentKey : null, false)
  tree.value?.$el.querySelectorAll('[role="treeitem"]').forEach((item: HTMLElement) => item.setAttribute('aria-selected', String(item.dataset.key === props.currentKey)))
}
watch([() => props.nodes, () => props.currentKey, query], sync, { flush: 'post', immediate: true })
function choose(node: DirectoryNode) { sync(); emit('select', node.key) }
function keyboard(event: KeyboardEvent) {
  const item = event.target instanceof HTMLElement ? event.target.closest<HTMLElement>('[role="treeitem"]') : null
  if (!item || !['Enter',' ','ArrowLeft','ArrowRight','Home','End'].includes(event.key)) return
  const node = tree.value?.getNode(item.dataset.key!)
  if (!node) return
  event.preventDefault(); event.stopPropagation()
  if (event.key === 'Enter' || event.key === ' ') choose(node.data as DirectoryNode)
  else if (event.key === 'ArrowRight') {
    if (!node.isLeaf && !node.expanded) node.expand()
    else item.querySelector<HTMLElement>(':scope > .el-tree-node__children > [role="treeitem"]')?.focus()
  } else if (event.key === 'ArrowLeft') {
    if (!node.isLeaf && node.expanded) node.collapse()
    else item.parentElement?.closest<HTMLElement>('[role="treeitem"]')?.focus()
  } else {
    const items = [...tree.value!.$el.querySelectorAll('[role="treeitem"]')].filter((element: HTMLElement) => element.getClientRects().length)
    const target = event.key === 'Home' ? items[0] : items[items.length - 1]
    target?.focus()
  }
}
</script>
<template>
  <el-tree v-if="nodes.length" v-show="hasMatches" ref="tree" class="category-folder-tree" :data="nodes" node-key="key" :props="{ label: 'name', children: 'children' }" :icon="ChevronRight" :indent="22" default-expand-all highlight-current :current-node-key="currentKey ?? undefined" :expand-on-click-node="false" :filter-node-method="matches" :aria-label="label" @node-click="choose" @keydown.capture="keyboard">
    <template #default="{ node, data }"><span class="category-folder-node" :class="{ 'is-selected': currentKey === data.key }"><component :is="currentKey === data.key || (node.expanded && !node.isLeaf) ? FolderOpen : Folder" :size="17" :stroke-width="1.7" class="category-folder-icon" aria-hidden="true" /><span class="category-node-name">{{ data.name }}</span><small class="category-node-count">{{ data.questionCount }}</small></span></template>
  </el-tree>
  <p v-if="!nodes.length || !hasMatches" class="category-directory-empty" role="status">{{ query ? '未找到匹配分类' : '暂无分类' }}</p>
</template>
<style scoped>
.category-folder-tree { --el-tree-node-hover-bg-color: var(--primary-50); --el-tree-text-color: var(--text-700); background: transparent; padding:2px 0; }
.category-folder-node { display:flex; align-items:center; gap:9px; min-width:0; flex:1; padding-right:10px; font-size:13px; }
.category-folder-icon { flex-shrink:0; color:var(--text-500);  }
.category-node-name { min-width:0; overflow-wrap:anywhere; white-space:normal; line-height:1.5; }
.category-node-count { flex-shrink:0; margin-left:auto; color:var(--text-500); font-size:12px; font-variant-numeric:tabular-nums; }
.category-folder-node.is-selected, .category-folder-node.is-selected :is(.category-folder-icon,.category-node-count) { color:var(--primary-700); }
.category-folder-node.is-selected { font-weight:600; }
.category-folder-tree :deep(.el-tree-node__content) { min-height:38px; height:auto; padding-block:7px; border-radius:6px; }
.category-folder-tree :deep(.el-tree-node__expand-icon) { padding:5px; flex-shrink:0; color:var(--text-500); }
.category-folder-tree :deep(.el-tree-node__expand-icon.is-leaf) { color:transparent; }
.category-folder-tree :deep(.el-tree-node.is-current > .el-tree-node__content) { background:var(--primary-50); }
.category-folder-tree :deep(.el-tree-node:focus-visible > .el-tree-node__content) { outline:2px solid var(--primary-600); outline-offset:-2px; }
.category-folder-tree :deep(.el-tree-node__children) { margin-left:20px; border-left:1px solid var(--border-200); }
.category-folder-tree :deep(.el-tree-node__children .el-tree-node__content) { padding-left:0 !important; }
.category-folder-tree :deep(.el-tree-node__content) { margin-block:3px; }
.category-directory-empty { padding:24px 8px; text-align:center; color:var(--text-500); font-size:13px; }
</style>
