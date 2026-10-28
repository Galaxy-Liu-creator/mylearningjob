import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { usePracticeStore } from '@/stores/practice'

type LaunchMode = 'practice' | 'review'
interface SetTarget { taskId: number; title: string; subjectId: number }
interface Launch extends SetTarget { mode: LaunchMode }

/** Shared entry behavior for the subject list and the set detail page. */
export function useSetLaunch() {
  const router = useRouter()
  const practice = usePracticeStore()
  const pending = ref<Launch | null>(null)
  const running = ref<Launch | null>(null)
  const error = ref('')
  const busy = computed(() => running.value !== null)

  async function run(target: Launch) {
    if (busy.value) return
    running.value = target
    error.value = ''
    try {
      if (target.mode === 'review') {
        await practice.startSetAnswerReview(target.taskId, target.title, target.subjectId)
      } else {
        await practice.startSet(target.taskId, target.title, target.subjectId)
      }
      pending.value = null
      await router.push('/practice')
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : '加载套题失败，请重试'
    } finally {
      running.value = null
    }
  }

  async function launch(target: SetTarget, mode: LaunchMode = 'practice') {
    if (busy.value || pending.value) return
    error.value = ''
    const selection = { ...target, mode }
    if (practice.hasActiveSession) pending.value = selection
    else await run(selection)
  }

  async function confirm() {
    if (pending.value) await run(pending.value)
  }

  function cancel() {
    if (busy.value) return
    pending.value = null
    error.value = ''
  }

  return { pending, running, busy, error, launch, confirm, cancel }
}
