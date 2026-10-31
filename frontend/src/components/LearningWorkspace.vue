<script setup lang="ts">
import AppSidebar from '@/components/AppSidebar.vue'
import PublicHeader from '@/components/PublicHeader.vue'
import '@/styles/learning-workspace.css'

withDefaults(defineProps<{ header?: boolean; flush?: boolean }>(), { header: true, flush: false })
</script>

<template>
  <div class="learning-workspace" data-ui-version="v3" :class="{ 'is-flush': flush }">
    <PublicHeader v-if="header" />
    <div class="learning-workspace-body">
      <AppSidebar />
      <component :is="header ? 'main' : 'div'" class="learning-workspace-content">
        <slot />
      </component>
    </div>
  </div>
</template>
