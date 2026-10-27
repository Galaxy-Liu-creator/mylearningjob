<script setup lang="ts">
import { RouterView, useRoute, useRouter } from 'vue-router'
import { ArrowLeft } from 'lucide-vue-next'
import LearningWorkspace from '@/components/LearningWorkspace.vue'

const route = useRoute()
const router = useRouter()
function goBack() {
  if (window.history.state?.back) router.back()
  else router.push('/study/dashboard')
}
</script>

<template>
  <LearningWorkspace :flush="route.name === 'settings-profile'">
    <div :class="{ 'settings-content': route.name !== 'settings-profile' }">
      <button v-if="route.name === 'settings-security'" type="button" class="settings-back learning-text-link" @click="goBack">
        <ArrowLeft :size="16" aria-hidden="true" />返回
      </button>
      <RouterView />
    </div>
  </LearningWorkspace>
</template>

<style scoped>
.settings-content { max-width: 1160px; margin-inline: auto; }
.settings-back { padding: 6px 0; margin-bottom: 20px; }
</style>
