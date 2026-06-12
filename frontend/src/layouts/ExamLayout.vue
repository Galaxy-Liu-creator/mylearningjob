<script setup lang="ts">
import { RouterView } from 'vue-router'
</script>

<template>
  <div class="exam-layout">
    <RouterView v-slot="{ Component }">
      <Transition name="page" mode="out-in">
        <component :is="Component" />
      </Transition>
    </RouterView>
  </div>
</template>

<style scoped>
.exam-layout {
  min-height: 100vh;
  background: var(--bg-page);
}
</style>
