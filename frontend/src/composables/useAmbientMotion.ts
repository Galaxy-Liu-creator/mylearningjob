import { onBeforeUnmount, onMounted, ref, type Ref } from 'vue'

/** Decorative motion runs only while visible and allowed by the user's preference. */
export function useAmbientMotion(target: Ref<HTMLElement | null>) {
  const motionActive = ref(false)
  let observer: IntersectionObserver | undefined
  let preference: MediaQueryList | undefined
  let inView = false
  const update = () => {
    motionActive.value = inView && !document.hidden && !preference?.matches
  }

  onMounted(() => {
    preference = window.matchMedia('(prefers-reduced-motion: reduce)')
    preference.addEventListener('change', update)
    document.addEventListener('visibilitychange', update)
    observer = new IntersectionObserver(([entry]) => {
      inView = entry?.isIntersecting ?? false
      update()
    })
    if (target.value) observer.observe(target.value)
  })

  onBeforeUnmount(() => {
    observer?.disconnect()
    preference?.removeEventListener('change', update)
    document.removeEventListener('visibilitychange', update)
  })

  return { motionActive }
}
