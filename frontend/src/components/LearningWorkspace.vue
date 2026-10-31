<script setup lang="ts">
import { ref } from 'vue'
import AppSidebar from '@/components/AppSidebar.vue'
import PublicHeader from '@/components/PublicHeader.vue'
import { useSurfaceLight } from '@/composables/useSurfaceLight'
import '@/styles/learning-workspace.css'
import '@/styles/workspace-materials.css'
import '@/styles/workspace-surfaces.css'

const workspace = ref<HTMLElement | null>(null)
useSurfaceLight(workspace)

withDefaults(defineProps<{ header?: boolean; flush?: boolean }>(), { header: true, flush: false })
</script>

<template>
  <div ref="workspace" class="learning-workspace" data-ui-version="v3" :class="{ 'is-flush': flush }">
    <PublicHeader v-if="header" />
    <div class="learning-workspace-body">
      <AppSidebar />
      <component :is="header ? 'main' : 'div'" class="learning-workspace-content">
        <slot />
      </component>
    </div>
  </div>
</template>
