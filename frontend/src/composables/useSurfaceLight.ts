import { onMounted, onUnmounted, type Ref } from 'vue'

/** One delegated light source per workspace; only the hovered surface is painted. */
export function useSurfaceLight(workspace: Ref<HTMLElement | null>) {
  let dispose: (() => void) | undefined

  onMounted(() => {
    const root = workspace.value
    if (!root || typeof window.matchMedia !== 'function') return
    const preference = window.matchMedia('(hover: hover) and (pointer: fine) and (prefers-reduced-motion: no-preference)')
    let frame = 0
    let current: HTMLElement | null = null
    let bounds: DOMRect | null = null
    let scaleX = 1
    let scaleY = 1
    let pending: { target: HTMLElement | null; x: number; y: number } | null = null
    const invalidate = () => { bounds = null }
    const observer = typeof ResizeObserver === 'undefined' ? undefined : new ResizeObserver(invalidate)
    observer?.observe(root)

    function clearCurrent() {
      if (!current) return
      observer?.unobserve(current)
      current.style.removeProperty('--light-x')
      current.style.removeProperty('--light-y')
      current.style.removeProperty('--light-opacity')
      current.removeAttribute('data-light-active')
      current = null
      bounds = null
    }
    function stop() {
      cancelAnimationFrame(frame)
      frame = 0
      pending = null
      clearCurrent()
    }
    function render() {
      frame = 0
      const point = pending
      pending = null
      if (!point?.target?.isConnected || !root!.contains(point.target)) { clearCurrent(); return }
      // Measure before style writes, and reuse bounds until layout/scroll changes.
      const reuseBounds = point.target === current && bounds !== null
      const rect = reuseBounds ? bounds! : point.target.getBoundingClientRect()
      const nextScaleX = reuseBounds ? scaleX : rect.width / (point.target.offsetWidth || 1)
      const nextScaleY = reuseBounds ? scaleY : rect.height / (point.target.offsetHeight || 1)
      if (point.target !== current) {
        clearCurrent()
        current = point.target
        observer?.observe(current)
      }
      bounds = rect
      scaleX = nextScaleX
      scaleY = nextScaleY
      current.style.setProperty('--light-x', `${(point.x - rect.left) / scaleX}px`)
      current.style.setProperty('--light-y', `${(point.y - rect.top) / scaleY}px`)
      current.style.setProperty('--light-opacity', '1')
      current.setAttribute('data-light-active', '')
    }
    function move(event: PointerEvent) {
      if (!preference.matches || document.hidden || event.pointerType === 'touch') return
      const target = event.target instanceof Element ? event.target.closest<HTMLElement>('.glass-surface') : null
      pending = { target, x: event.clientX, y: event.clientY }
      if (!frame) frame = requestAnimationFrame(render)
    }
    function visibility() { if (document.hidden) stop() }
    root.addEventListener('pointermove', move, { passive: true })
    root.addEventListener('pointerleave', stop)
    root.addEventListener('scroll', invalidate, { passive: true, capture: true })
    window.addEventListener('resize', invalidate, { passive: true })
    window.addEventListener('blur', stop)
    document.addEventListener('visibilitychange', visibility)
    preference.addEventListener('change', stop)
    dispose = () => {
      stop()
      observer?.disconnect()
      root.removeEventListener('pointermove', move)
      root.removeEventListener('pointerleave', stop)
      root.removeEventListener('scroll', invalidate, true)
      window.removeEventListener('resize', invalidate)
      window.removeEventListener('blur', stop)
      document.removeEventListener('visibilitychange', visibility)
      preference.removeEventListener('change', stop)
    }
  })
  onUnmounted(() => dispose?.())
}
