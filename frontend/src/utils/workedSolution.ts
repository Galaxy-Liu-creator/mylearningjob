import { renderReaderMarkdown } from '@/utils/readerMarkdown'

const FENCE_OPEN_RE = /^ {0,3}(`{3,}|~{3,})(.*)$/
const MD_HEADING_RE = /^#{1,6}\s+(.+)$/
const TABLE_LINE_RE = /^\s*\|.*\|\s*$/
const TABLE_SEP_RE = /^\s*\|?(?:\s*:?-{3,}:?\s*\|)+\s*:?-{3,}:?\s*\|?\s*$/

const GROUP_HEADING_RE = /^(?:(?:\d+[.、]|[（(]\d+[)）]|[一二三四五六七八九十]+[、.])\s*)?[^：:。！？!?]{2,26}[：:]$/
const ORDERED_ITEM_RE = /^(?:(\d+)[.、]\s+|（(\d+)）\s*|\((\d+)\)\s*|[①②③④⑤⑥⑦⑧⑨⑩]\s*)(.+)$/
const UNORDERED_ITEM_RE = /^[-*+•]\s+(.+)$/
const TIME_STEP_RE = /^((?:t\s*=\s*\d+(?:\.\d+)?(?:\s*(?:ms|s))?|\d+(?:\.\d+)?(?:\s*(?:ms|s))?\s*时刻|T\d+\s*时刻))(?:[：:，,]\s*|\s*)(.+)$/
const LABELED_STEP_RE = /^([^：:。，,；;()（）\s][^：:。，,；;()（）]{0,11})[：:]\s*(.+)$/

const CONCLUSION_OR_SUMMARY_RE = /^(?:因此|所以|综上|由此|最终|所有|故|平均|总计|合计|注意|说明|\.{3}|…)/

const INLINE_STEP_SPLIT_RE =
  /([。！？!?；;])\s*(?=(?:\d+(?:\.\d+)?(?:\s*(?:ms|s))?\s*时刻|T\d+\s*时刻|步骤\s*\d+|第[一二三四五六七八九十\d]+步|顺序执行|交叉执行|并发执行|情况[一二三四\d]+|方案[一二三四\d]+|方法[一二三四\d]+|作业\s*\d+|进程\s*[A-Za-z0-9]+|输入进程|计算进程|初始条件|执行过程|调度顺序|周转时间|计算过程|结论)[：:，,])/g

const INLINE_ENUM_SPLIT_RE = /([。！？!?；;])\s*(?=(?:（\d+）|\(\d+\)|[①②③④⑤⑥⑦⑧⑨⑩]))/g

const INLINE_FINAL_SPLIT_RE = /([。！？!?])\s*(?=(?:最终|因此|综上|由此可见))/g

function isClosingFence(line: string, fenceChar: string, fenceLen: number): boolean {
  const trimmed = line.trim()
  if (trimmed.length < fenceLen) return false
  for (let i = 0; i < trimmed.length; i++) {
    if (trimmed[i] !== fenceChar) return false
  }
  return true
}

function splitInlineSteps(line: string): string[] {
  let text = line.replace(INLINE_STEP_SPLIT_RE, '$1\n')
  text = text.replace(INLINE_ENUM_SPLIT_RE, '$1\n')
  if (text.includes('\n')) {
    text = text.replace(INLINE_FINAL_SPLIT_RE, '$1\n')
  }
  return text
    .split('\n')
    .map((part) => part.trim())
    .filter(Boolean)
}

function boldLeadLabelIfPresent(content: string): string {
  const trimmed = content.trim()
  if (!trimmed || trimmed.startsWith('**')) return trimmed
  const timeMatch = TIME_STEP_RE.exec(trimmed)
  if (timeMatch) {
    return `**${timeMatch[1].trim()}**：${timeMatch[2].trim()}`
  }
  const labelMatch = LABELED_STEP_RE.exec(trimmed)
  if (labelMatch) {
    const key = labelMatch[1].trim()
    if (!/^https?$/i.test(key) && !/^(?:var|int|void|struct|return)$/i.test(key)) {
      return `**${key}**：${labelMatch[2].trim()}`
    }
  }
  return trimmed
}

type LineKind =
  | { type: 'heading'; text: string }
  | { type: 'ordered'; num: string; body: string }
  | { type: 'unordered'; body: string }
  | { type: 'timestep'; label: string; body: string }
  | { type: 'labeled'; label: string; body: string }
  | { type: 'plain'; text: string }

function classifyLine(line: string): LineKind {
  const mdHeading = MD_HEADING_RE.exec(line)
  if (mdHeading) {
    return { type: 'heading', text: mdHeading[1].trim() }
  }
  if (GROUP_HEADING_RE.test(line)) {
    return { type: 'heading', text: line.replace(/[：:]$/, '').trim() }
  }
  const ordered = ORDERED_ITEM_RE.exec(line)
  if (ordered) {
    const num = ordered[1] || ordered[2] || ordered[3] || '1'
    return { type: 'ordered', num, body: ordered[4].trim() }
  }
  const unordered = UNORDERED_ITEM_RE.exec(line)
  if (unordered) {
    return { type: 'unordered', body: unordered[1].trim() }
  }
  const timeStep = TIME_STEP_RE.exec(line)
  if (timeStep) {
    return { type: 'timestep', label: timeStep[1].trim(), body: timeStep[2].trim() }
  }
  const labeled = LABELED_STEP_RE.exec(line)
  if (labeled) {
    const key = labeled[1].trim()
    if (!/^https?$/i.test(key) && !/^(?:var|int|void|struct|return)$/i.test(key)) {
      return { type: 'labeled', label: key, body: labeled[2].trim() }
    }
  }
  return { type: 'plain', text: line }
}

function formatProseLines(proseLines: string[]): string {
  const expanded: string[] = []
  for (const raw of proseLines) {
    const trimmed = raw.trim()
    if (!trimmed) {
      if (expanded.length && expanded[expanded.length - 1] !== '') {
        expanded.push('')
      }
      continue
    }
    for (const piece of splitInlineSteps(trimmed)) {
      expanded.push(piece)
    }
  }

  const classified: Array<LineKind | null> = expanded.map((line) => (line === '' ? null : classifyLine(line)))

  const out: string[] = []
  let prevBlockType: 'none' | 'heading' | 'ordered' | 'unordered' | 'plain' = 'none'
  let prevWasTimeStep = false
  let orderedSeq = 0

  const hasUpcomingStructuredStep = (fromIdx: number): boolean => {
    for (let j = fromIdx + 1; j < classified.length; j++) {
      const next = classified[j]
      if (!next) continue
      return next.type === 'timestep' || next.type === 'labeled' || next.type === 'ordered' || next.type === 'unordered'
    }
    return false
  }

  const pushBlankIfNeeded = () => {
    if (out.length && out[out.length - 1] !== '') {
      out.push('')
    }
  }

  for (let i = 0; i < classified.length; i++) {
    const item = classified[i]
    if (!item) {
      pushBlankIfNeeded()
      prevBlockType = 'none'
      prevWasTimeStep = false
      orderedSeq = 0
      continue
    }

    if (item.type === 'heading') {
      pushBlankIfNeeded()
      out.push(`#### ${item.text}`)
      out.push('')
      prevBlockType = 'heading'
      prevWasTimeStep = false
      orderedSeq = 0
      continue
    }

    if (item.type === 'ordered') {
      if (prevBlockType !== 'ordered') {
        pushBlankIfNeeded()
        orderedSeq = 0
      }
      orderedSeq++
      out.push(`${orderedSeq}. ${boldLeadLabelIfPresent(item.body)}`)
      prevBlockType = 'ordered'
      prevWasTimeStep = false
      continue
    }

    if (item.type === 'unordered') {
      if (prevBlockType !== 'unordered') {
        pushBlankIfNeeded()
      }
      out.push(`- ${boldLeadLabelIfPresent(item.body)}`)
      prevBlockType = 'unordered'
      prevWasTimeStep = false
      orderedSeq = 0
      continue
    }

    if (item.type === 'timestep') {
      if (prevBlockType !== 'unordered') {
        pushBlankIfNeeded()
      }
      out.push(`- **${item.label}**：${item.body}`)
      prevBlockType = 'unordered'
      prevWasTimeStep = true
      orderedSeq = 0
      continue
    }

    if (item.type === 'labeled') {
      if (prevBlockType !== 'unordered') {
        pushBlankIfNeeded()
      }
      out.push(`- **${item.label}**：${item.body}`)
      prevBlockType = 'unordered'
      prevWasTimeStep = false
      orderedSeq = 0
      continue
    }

    // plain line: attach as continuation only for intermediate time-step explanations
    if (
      prevWasTimeStep &&
      !CONCLUSION_OR_SUMMARY_RE.test(item.text) &&
      hasUpcomingStructuredStep(i)
    ) {
      out.push(`  ${item.text}`)
      continue
    }

    pushBlankIfNeeded()
    out.push(item.text)
    out.push('')
    prevBlockType = 'plain'
    prevWasTimeStep = false
    orderedSeq = 0
  }

  return out.join('\n').replace(/\n{3,}/g, '\n\n').trim()
}

/**
 * 将例题解析原文整理为分步清晰的 Markdown：
 * - 完整保留代码块与原生 Markdown 表格；
 * - 识别时间节点（如 `0时刻`、`10时刻`）、显式序号（`1.`/`（1）`）、分类标签（`作业1：`、`顺序执行：`）与分组小标题（`调度过程：`），
 *   把挤在一起的单换行或单段推导拆分为独立步骤；
 * - 自动将汇总/结论句与最后一步分离，避免被吞进步骤列表末尾。
 */
export function formatWorkedSolutionMarkdown(raw: string): string {
  const normalized = raw.replace(/\r\n/g, '\n').replace(/\r/g, '\n').trim()
  if (!normalized) return ''

  const lines = normalized.split('\n')
  const segments: Array<{ kind: 'raw' | 'prose'; lines: string[] }> = []
  let proseBuf: string[] = []

  const flushProse = () => {
    if (proseBuf.length) {
      segments.push({ kind: 'prose', lines: proseBuf })
      proseBuf = []
    }
  }

  let i = 0
  while (i < lines.length) {
    const line = lines[i]
    const fenceMatch = FENCE_OPEN_RE.exec(line)
    if (fenceMatch && (fenceMatch[1][0] === '~' || !fenceMatch[2].includes('`'))) {
      flushProse()
      const fenceChar = fenceMatch[1][0]
      const fenceLen = fenceMatch[1].length
      const codeLines = [line]
      i++
      while (i < lines.length) {
        codeLines.push(lines[i])
        if (isClosingFence(lines[i], fenceChar, fenceLen)) {
          i++
          break
        }
        i++
      }
      segments.push({ kind: 'raw', lines: codeLines })
      continue
    }

    if (
      i + 1 < lines.length &&
      TABLE_LINE_RE.test(line) &&
      TABLE_SEP_RE.test(lines[i + 1])
    ) {
      flushProse()
      const tableLines = [line, lines[i + 1]]
      i += 2
      while (i < lines.length && TABLE_LINE_RE.test(lines[i])) {
        tableLines.push(lines[i])
        i++
      }
      segments.push({ kind: 'raw', lines: tableLines })
      continue
    }

    proseBuf.push(line)
    i++
  }
  flushProse()

  return segments
    .map((seg) => (seg.kind === 'raw' ? seg.lines.join('\n') : formatProseLines(seg.lines)))
    .filter(Boolean)
    .join('\n\n')
    .trim()
}

/**
 * 渲染分步例题解析 HTML（经 DOMPurify 白名单消毒，禁用列表转表格以保持步骤顺序清晰）。
 */
export function renderWorkedSolution(raw: string): string {
  const formatted = formatWorkedSolutionMarkdown(raw)
  if (!formatted) return ''
  return renderReaderMarkdown(formatted, { rawMarkdown: true, breaks: true })
}
