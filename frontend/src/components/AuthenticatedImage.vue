<script setup lang="ts">
import { onBeforeUnmount, ref, useAttrs, watch } from 'vue'
import {
  evictAuthenticatedImage,
  getCachedAuthenticatedImage,
  loadAuthenticatedImage,
} from '@/utils/authenticatedImageCache'

defineOptions({ inheritAttrs: false })

const props = withDefaults(defineProps<{ src: string; alt?: string }>(), { alt: '' })
const emit = defineEmits<{ error: [] }>()
const attrs = useAttrs()

const resolvedSrc = ref(getCachedAuthenticatedImage(props.src))
let requestVersion = 0

async function resolveSource(src: string) {
  const version = ++requestVersion
  const immediate = getCachedAuthenticatedImage(src)
  if (immediate) {
    resolvedSrc.value = immediate
    return
  }

  resolvedSrc.value = ''
  if (!src) return

  try {
    const objectUrl = await loadAuthenticatedImage(src)
    if (version !== requestVersion) return
    resolvedSrc.value = objectUrl
  } catch {
    if (version === requestVersion) emit('error')
  }
}

function handleImgError() {
  evictAuthenticatedImage(props.src)
  emit('error')
}

watch(
  () => props.src,
  (src) => {
    void resolveSource(src)
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  requestVersion += 1
})
</script>

<template>
  <img v-if="resolvedSrc" :src="resolvedSrc" :alt="alt" v-bind="attrs" @error="handleImgError" />
  <span v-else class="auth-img-placeholder" v-bind="attrs" aria-hidden="true" />
</template>

<style scoped>
.auth-img-placeholder {
  display: inline-block;
  flex-shrink: 0;
  background: var(--surface-raised, rgba(128, 128, 128, 0.14));
}
</style>
