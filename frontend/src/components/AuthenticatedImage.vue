<script setup lang="ts">
import { onBeforeUnmount, ref, useAttrs, watch } from 'vue'
import { download } from '@/utils/request'

defineOptions({ inheritAttrs: false })

const props = withDefaults(defineProps<{ src: string; alt?: string }>(), { alt: '' })
const emit = defineEmits<{ error: [] }>()
const attrs = useAttrs()

const resolvedSrc = ref('')
let objectUrl: string | undefined
let requestVersion = 0

function revokeObjectUrl() {
  if (objectUrl) {
    URL.revokeObjectURL(objectUrl)
    objectUrl = undefined
  }
}

async function resolveSource(src: string) {
  const version = ++requestVersion
  revokeObjectUrl()
  resolvedSrc.value = ''

  // 受保护下载端点要求 Bearer Token；原生 <img> 无法附带该请求头。
  if (!src.startsWith('/api/files/')) {
    resolvedSrc.value = src
    return
  }

  try {
    const response = await download(src)
    const contentType = String(response.headers['content-type'] ?? '')
    if (!contentType.toLowerCase().startsWith('image/')) {
      throw new Error('Protected image response is not an image')
    }
    if (version !== requestVersion) return

    objectUrl = URL.createObjectURL(response.data)
    resolvedSrc.value = objectUrl
  } catch {
    if (version === requestVersion) emit('error')
  }
}

watch(() => props.src, resolveSource, { immediate: true })
onBeforeUnmount(() => {
  requestVersion += 1
  revokeObjectUrl()
})
</script>

<template>
  <img v-if="resolvedSrc" :src="resolvedSrc" :alt="alt" v-bind="attrs" @error="emit('error')" />
</template>
