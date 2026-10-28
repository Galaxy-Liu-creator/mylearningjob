import { computed, onBeforeUnmount, ref, toValue, watch, type MaybeRefOrGetter, type Ref } from 'vue'
import type { Score, ZxcvbnResult } from '@zxcvbn-ts/core'

export type PasswordStrengthLevel = '极弱' | '弱' | '一般' | '强' | '很强'

const LEVELS: readonly PasswordStrengthLevel[] = ['极弱', '弱', '一般', '强', '很强']
const MIN_PASSWORD_LENGTH = 12
const MAX_PASSWORD_LENGTH = 128
const MIN_ACCEPTED_SCORE = 3
const EVALUATION_DELAY_MS = 150
export const PASSWORD_ALLOWED_SYMBOLS = '#&_'
export const PASSWORD_CHARACTER_RULE_TEXT = '仅允许字母、数字及特定字符#&_'
const ALLOWED_PASSWORD_PATTERN = /^[A-Za-z0-9#&_]+$/

type PasswordEvaluator = {
  check(password: string, userInputs?: (string | number)[]): ZxcvbnResult
}

let evaluatorPromise: Promise<PasswordEvaluator> | null = null

async function loadEvaluator(): Promise<PasswordEvaluator> {
  if (!evaluatorPromise) {
    evaluatorPromise = Promise.all([
      import('@zxcvbn-ts/core'),
      import('@zxcvbn-ts/language-common'),
      import('@zxcvbn-ts/language-en'),
      import('@zxcvbn-ts/language-zh'),
    ]).then(([core, commonPackage, enPackage, zhPackage]) =>
      new core.ZxcvbnFactory({
        translations: zhPackage.translations,
        graphs: commonPackage.adjacencyGraphs,
        dictionary: {
          ...commonPackage.dictionary,
          ...enPackage.dictionary,
        },
        useLevenshteinDistance: true,
        maxLength: MAX_PASSWORD_LENGTH,
      }),
    ).catch((error) => {
      evaluatorPromise = null
      throw error
    })
  }
  return evaluatorPromise
}

function unicodeLength(value: string): number {
  return Array.from(value).length
}

function normalizeInputs(inputs: string[]): string[] {
  return inputs.map((value) => value.trim()).filter(Boolean)
}

function containsAccountInfo(password: string, inputs: string[]): boolean {
  const normalizedPassword = password.normalize('NFC').toLocaleLowerCase()
  return inputs.some((input) => {
    const normalizedInput = input.normalize('NFC').toLocaleLowerCase()
    return unicodeLength(normalizedInput) >= 3 && normalizedPassword.includes(normalizedInput)
  })
}

function mostUsefulFeedback(result: ZxcvbnResult, score: Score, minimumScore: number, usesEntropyPolicy: boolean): string {
  if (usesEntropyPolicy && score >= minimumScore) return '本地强度评估通过，保存时完成服务端安全检查。'
  const suggestion = result.feedback.suggestions.find(Boolean)
  if (suggestion) return suggestion
  if (result.feedback.warning) return result.feedback.warning
  if (score >= minimumScore) return '已达到普通账号要求，避免在其他网站重复使用。'
  if (minimumScore === 4) return '当前账号需要更高强度，请增加长度并避开日期、连续或重复字符。'
  return '尝试使用更长、彼此无关的词语组合。'
}

export function usePasswordStrength(
  password: Ref<string>,
  userInputs: Ref<string[]>,
  minimumEntropy?: MaybeRefOrGetter<number>,
) {
  const score = ref<Score | null>(null)
  const feedback = ref('')
  const evaluating = ref(false)
  const evaluationFailed = ref(false)
  const entropy = ref<number | null>(null)
  const requiredEntropy = computed(() => minimumEntropy === undefined ? 0 : toValue(minimumEntropy))
  const minimumScore = computed(() => requiredEntropy.value >= 50 ? 4 : MIN_ACCEPTED_SCORE)
  let timer: ReturnType<typeof setTimeout> | undefined
  let evaluationVersion = 0

  const characterCount = computed(() => unicodeLength(password.value))
  const lengthOk = computed(
    () => characterCount.value >= MIN_PASSWORD_LENGTH && characterCount.value <= MAX_PASSWORD_LENGTH,
  )
  const characterSetOk = computed(
    () => !password.value || ALLOWED_PASSWORD_PATTERN.test(password.value),
  )
  const accountInfoOk = computed(
    () => !password.value || !containsAccountInfo(password.value, normalizeInputs(userInputs.value)),
  )
  const level = computed<PasswordStrengthLevel | ''>(() =>
    score.value === null ? '' : LEVELS[score.value],
  )
  const meetsRequirement = computed(
    () =>
      lengthOk.value &&
      characterSetOk.value &&
      accountInfoOk.value &&
      score.value !== null &&
      score.value >= minimumScore.value &&
      (requiredEntropy.value === 0 || entropy.value !== null && entropy.value >= requiredEntropy.value),
  )

  async function evaluateNow(): Promise<void> {
    if (timer) clearTimeout(timer)
    const currentPassword = password.value
    const version = ++evaluationVersion

    if (!currentPassword) {
      score.value = null
      entropy.value = null
      feedback.value = ''
      evaluating.value = false
      evaluationFailed.value = false
      return
    }

    if (characterCount.value > MAX_PASSWORD_LENGTH) {
      score.value = 0
      feedback.value = `密码不能超过 ${MAX_PASSWORD_LENGTH} 个字符。`
      evaluating.value = false
      return
    }

    if (!characterSetOk.value) {
      score.value = 0
      feedback.value = PASSWORD_CHARACTER_RULE_TEXT
      evaluating.value = false
      return
    }

    evaluating.value = true
    evaluationFailed.value = false
    try {
      const evaluator = await loadEvaluator()
      const result = evaluator.check(currentPassword, normalizeInputs(userInputs.value))
      if (version !== evaluationVersion || currentPassword !== password.value) return
      entropy.value = Math.log2(Math.max(1, result.guesses))
      // Settings use the same 35/50-bit thresholds as the server. Other forms keep their existing scale.
      const entropyScore: Score = entropy.value >= 50 ? 4 : entropy.value >= 35 ? 3 : 2
      score.value = minimumEntropy === undefined ? result.score : Math.min(result.score, entropyScore) as Score
      feedback.value = accountInfoOk.value
        ? mostUsefulFeedback(result, score.value, minimumScore.value, minimumEntropy !== undefined)
        : '密码中包含账号或产品信息，请换用无关的词语组合。'
    } catch {
      if (version !== evaluationVersion) return
      score.value = null
      entropy.value = null
      feedback.value = '密码强度组件暂时不可用，提交时仍会由服务端检查。'
      evaluationFailed.value = true
    } finally {
      if (version === evaluationVersion) evaluating.value = false
    }
  }

  function scheduleEvaluation(): void {
    if (timer) clearTimeout(timer)
    evaluationVersion += 1
    score.value = null
    entropy.value = null
    feedback.value = ''
    evaluationFailed.value = false
    if (!password.value) {
      void evaluateNow()
      return
    }
    evaluating.value = true
    timer = setTimeout(() => void evaluateNow(), EVALUATION_DELAY_MS)
  }

  watch([password, userInputs, requiredEntropy], scheduleEvaluation, { deep: true })
  onBeforeUnmount(() => {
    if (timer) clearTimeout(timer)
    evaluationVersion += 1
  })

  return {
    score,
    level,
    feedback,
    evaluating,
    evaluationFailed,
    characterCount,
    lengthOk,
    characterSetOk,
    accountInfoOk,
    meetsRequirement,
    minLength: MIN_PASSWORD_LENGTH,
    maxLength: MAX_PASSWORD_LENGTH,
    minAcceptedScore: MIN_ACCEPTED_SCORE,
    evaluateNow,
  }
}
