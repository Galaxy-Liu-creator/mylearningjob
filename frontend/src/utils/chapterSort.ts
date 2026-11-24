/**
 * 讲义/套题等学习资源的章节自然排序（按章节号从小到大，与后端 ChapterOrderComparator 规则对齐）。
 */

const CN_CHAPTER_MARKER =
  /第\s*([零〇一二两三四五六七八九十百千0-9]+(?:\.[0-9]+)*)\s*(?:章|讲|单元|篇|节|课|部分|模块|专题|周|回|卷)/g

const EN_CHAPTER_MARKER =
  /(?<![A-Za-z])(?:chapter|chap\.?|ch\.?|unit|lecture|lec\.?|lesson|section|sec\.?|part|module|week)\s*[-_.:：]?\s*([0-9]+(?:\.[0-9]+)*|[IVXLCDM]+)(?![A-Za-z0-9])/gi

const CHAIN_SEPARATOR = /^[\s·•\-_—:：/、（）()【】[\]]*$/
const LEADING_DOTTED_ARABIC = /^[【[(（]?\s*([0-9]+(?:\.[0-9]+)+)/
const LEADING_PLAIN_ARABIC = /^[【[(（]?\s*([0-9]+)(?:\s*[】\])）]|[.\s、\-_—:：/])/
const LEADING_BRACKETED_CN = /^[（(【[]\s*([零〇一二两三四五六七八九十百千]+)\s*[）)】\]]/
const LEADING_DELIMITED_CN = /^([零〇一二两三四五六七八九十百千]+)\s*[、.]/

const CN_DIGITS: Record<string, number> = {
  零: 0,
  〇: 0,
  一: 1,
  二: 2,
  两: 2,
  三: 3,
  四: 4,
  五: 5,
  六: 6,
  七: 7,
  八: 8,
  九: 9,
}

const CN_UNITS: Record<string, number> = {
  十: 10,
  百: 100,
  千: 1000,
}

const ROMAN_VALUES: Record<string, number> = {
  I: 1,
  V: 5,
  X: 10,
  L: 50,
  C: 100,
  D: 500,
  M: 1000,
}

const naturalCollator = new Intl.Collator('zh-CN', { numeric: true, sensitivity: 'base' })

function normalizeTitle(raw: string | null | undefined): string {
  if (!raw) return ''
  return raw
    .trim()
    .replace(/[０-９]/g, (ch) => String.fromCharCode(ch.charCodeAt(0) - 0xfee0))
    .replace(/．/g, '.')
}

function parseChineseNumber(token: string): number | null {
  if (!token) return null
  let hasUnit = false
  for (const ch of token) {
    if (ch in CN_UNITS) {
      hasUnit = true
    } else if (!(ch in CN_DIGITS)) {
      return null
    }
  }
  if (!hasUnit) {
    let value = 0
    for (const ch of token) {
      const d = CN_DIGITS[ch]
      if (d === undefined) return null
      value = value * 10 + d
    }
    return value
  }

  let total = 0
  let currentDigit: number | null = null
  for (const ch of token) {
    if (ch in CN_DIGITS) {
      currentDigit = CN_DIGITS[ch]!
    } else if (ch in CN_UNITS) {
      total += (currentDigit ?? 1) * CN_UNITS[ch]!
      currentDigit = null
    } else {
      return null
    }
  }
  if (currentDigit !== null) {
    total += currentDigit
  }
  return total
}

function parseRoman(token: string): number | null {
  const upper = token.toUpperCase()
  let total = 0
  let prev = 0
  for (let i = upper.length - 1; i >= 0; i--) {
    const val = ROMAN_VALUES[upper[i]!]
    if (!val) return null
    total += val < prev ? -val : val
    prev = val
  }
  return total > 0 ? total : null
}

function parseSingleNumber(token: string, allowRoman: boolean): number | null {
  if (!token) return null
  if (/^[0-9]+$/.test(token)) {
    const n = Number.parseInt(token, 10)
    return Number.isFinite(n) ? n : Number.MAX_SAFE_INTEGER
  }
  if (allowRoman && /^[IVXLCDM]+$/i.test(token)) {
    return parseRoman(token)
  }
  return parseChineseNumber(token)
}

function parseNumericToken(token: string, allowRoman: boolean): number[] {
  const trimmed = token.trim()
  if (!trimmed) return []
  if (trimmed.includes('.')) {
    const nums: number[] = []
    for (const part of trimmed.split('.')) {
      const val = parseSingleNumber(part, false)
      if (val === null) return []
      nums.push(val)
    }
    return nums
  }
  const single = parseSingleNumber(trimmed, allowRoman)
  return single === null ? [] : [single]
}

function extractChainedMatches(pattern: RegExp, input: string, allowRoman: boolean): number[] {
  pattern.lastIndex = 0
  let match = pattern.exec(input)
  if (!match) return []
  const result: number[] = []
  let lastEnd = -1
  while (match) {
    if (lastEnd >= 0) {
      const between = input.slice(lastEnd, match.index)
      if (!CHAIN_SEPARATOR.test(between)) break
    }
    const parsed = parseNumericToken(match[1] ?? '', allowRoman)
    if (!parsed.length) {
      if (!result.length) return []
      break
    }
    result.push(...parsed)
    lastEnd = match.index + match[0].length
    match = pattern.exec(input)
  }
  return result
}

export function extractChapterNumbers(rawTitle: string | null | undefined): number[] {
  const normalized = normalizeTitle(rawTitle)
  if (!normalized) return []

  const cn = extractChainedMatches(CN_CHAPTER_MARKER, normalized, false)
  if (cn.length) return cn

  const en = extractChainedMatches(EN_CHAPTER_MARKER, normalized, true)
  if (en.length) return en

  const dotted = LEADING_DOTTED_ARABIC.exec(normalized)
  if (dotted?.[1]) return parseNumericToken(dotted[1], false)

  const plainArabic = LEADING_PLAIN_ARABIC.exec(normalized)
  if (plainArabic?.[1]) return parseNumericToken(plainArabic[1], false)

  const bracketedCn = LEADING_BRACKETED_CN.exec(normalized)
  if (bracketedCn?.[1]) return parseNumericToken(bracketedCn[1], false)

  const delimitedCn = LEADING_DELIMITED_CN.exec(normalized)
  if (delimitedCn?.[1]) return parseNumericToken(delimitedCn[1], false)

  return []
}

export function compareChapterTitle(rawA: string | null | undefined, rawB: string | null | undefined): number {
  const normA = normalizeTitle(rawA)
  const normB = normalizeTitle(rawB)
  const segA = extractChapterNumbers(normA)
  const segB = extractChapterNumbers(normB)

  const hasA = segA.length > 0
  const hasB = segB.length > 0
  if (hasA !== hasB) return hasA ? -1 : 1

  if (hasA) {
    const minLen = Math.min(segA.length, segB.length)
    for (let i = 0; i < minLen; i++) {
      if (segA[i]! !== segB[i]!) return segA[i]! - segB[i]!
    }
    if (segA.length !== segB.length) return segA.length - segB.length
  }

  return naturalCollator.compare(normA, normB)
}

export function sortByChapterOrder<T>(
  items: readonly T[],
  titleOf: (item: T) => string | null | undefined,
  createdAtOf?: (item: T) => string | null | undefined,
  idOf?: (item: T) => number | null | undefined,
): T[] {
  return [...items].sort((a, b) => {
    const byTitle = compareChapterTitle(titleOf(a), titleOf(b))
    if (byTitle !== 0) return byTitle

    if (createdAtOf) {
      const timeA = createdAtOf(a) ?? ''
      const timeB = createdAtOf(b) ?? ''
      if (timeA !== timeB) {
        if (!timeA) return 1
        if (!timeB) return -1
        return timeA.localeCompare(timeB)
      }
    }

    if (idOf) {
      return (idOf(a) ?? Number.MAX_SAFE_INTEGER) - (idOf(b) ?? Number.MAX_SAFE_INTEGER)
    }

    return 0
  })
}
