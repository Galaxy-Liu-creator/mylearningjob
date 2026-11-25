import type { ResourceBlockImageVO } from '@/api/resource'
import { renderReaderMarkdown, type RenderReaderMarkdownOptions } from '@/utils/readerMarkdown'

export type ContentFlowSegment =
  | { type: 'markdown'; html: string }
  | { type: 'figures'; images: ResourceBlockImageVO[] }

interface MarkdownUnit {
  kind: 'heading' | 'subheading' | 'content'
  raw: string
  plain: string
}

interface AnchorInfo {
  unitIndex: number
  ownText: string
  headingText: string
  sectionText: string
  hasVisualCue: boolean
  progress: number
  terms: Set<string>
  headingTerms: Set<string>
  sectionTerms: Set<string>
}

const EXPLICIT_FIGURE_MARKER_RE =
  /(?:^|\n)[ \t]*(?:\[\[(?:图|FIG)\s*[:：]\s*(IMG_\d+)\s*\]\]|\[图\s*[:：]\s*(IMG_\d+)\]|\[文档图片\s+(IMG_\d+)[^\]]*\])[ \t]*(?=\n|$)|\[\[(?:图|FIG)\s*[:：]\s*(IMG_\d+)\s*\]\]|\[图\s*[:：]\s*(IMG_\d+)\]|\[文档图片\s+(IMG_\d+)[^\]]*\]/gi

const VISUAL_CUE_RE = /(?:如下图所示|见下图|如下图|如图所示|图所示|如下表|见下表)/
const PAGE_NUMBER_RE = /\d+/g

const CAPTION_BOILERPLATE_RE =
  /(?:^|\s)(?:表|图)\s*\d+(?:[-.]\d+)?|示意图|示例图|结构图|流程图|关系图|转换图|分布图|对比图|原理图|架构图|组成图|计算示例|执行过程|界面示例|基本元素|配图|图片|照片|合影|表格|示例|图示/g

const STOP_WORDS = new Set([
  '系统', '操作', '方法', '问题', '机制', '过程', '基本', '概念', '实现',
  '方式', '信息', '结构', '管理', '控制', '模型', '原理', '算法', '分析',
  '说明', '表示', '包含', '之间', '其中', '以及', '通过', '进行', '使用',
  '具有', '可以', '一个', '两个', '多个', '四个', '不同', '相关', '对应',
])

function stripMarkdownFormatting(text: string): string {
  return text
    .replace(/```[\s\S]*?```/g, (block) => block.replace(/```[^\n]*\n?|\n?```/g, ' '))
    .replace(/`([^`]+)`/g, '$1')
    .replace(/!\[([^\]]*)\]\([^)]*\)/g, '$1')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/^#{1,6}\s+/gm, '')
    .replace(/[*_~>|]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
}

function extractTechnicalTerms(text: string, stripBoilerplate: boolean): string[] {
  let cleaned = stripMarkdownFormatting(text)
  if (stripBoilerplate) {
    cleaned = cleaned.replace(CAPTION_BOILERPLATE_RE, ' ')
  }
  const terms: string[] = []
  const seen = new Set<string>()
  const push = (t: string) => {
    const norm = t.trim().toLowerCase()
    if (!norm || seen.has(norm) || STOP_WORDS.has(norm)) return
    seen.add(norm)
    terms.push(norm)
  }

  // 1. 英文/技术标识符（如 PCB, PID, task_struct, PSW, FCFS, SJF, SPF, P1, s.value）
  const asciiMatches = cleaned.match(/[A-Za-z][A-Za-z0-9_.-]{1,}/g) ?? []
  for (const token of asciiMatches) {
    push(token)
    if (token.includes('_') || token.includes('.')) {
      for (const sub of token.split(/[_.]+/)) {
        if (sub.length >= 2) push(sub)
      }
    }
  }

  // 2. 中文短语与 2~4 字切分
  const zhChunks = cleaned.match(/[\u4e00-\u9fff]{2,}/g) ?? []
  for (const chunk of zhChunks) {
    const stripped = chunk.replace(/^[的与和及中在下内为对由是]+|[的与和及中在下内为对由是]+$/g, '')
    if (stripped.length >= 2) {
      if (stripped.length <= 6) push(stripped)
      for (let len = 2; len <= Math.min(4, stripped.length); len++) {
        for (let i = 0; i <= stripped.length - len; i++) {
          const gram = stripped.slice(i, i + len)
          if (/[的与和及中在]/.test(gram)) continue
          push(gram)
        }
      }
    }
  }

  return terms
}

function isHeadingLine(line: string): boolean {
  return /^#{1,6}\s+\S/.test(line.trim())
}

function isSubheadingLine(line: string): boolean {
  const trimmed = line.trim()
  if (!trimmed || trimmed.length > 48) return false
  // 如 **(1) 进程的定义** 或 **进程标识符信息**：
  return /^\*\*[^*\n]{2,36}\*\*[：:]?$/.test(trimmed)
}

function isListLine(line: string): boolean {
  return /^\s*(?:[-*+]|\d+[.)])\s+/.test(line)
}

function isTableLine(line: string): boolean {
  const trimmed = line.trim()
  return trimmed.includes('|') && (trimmed.startsWith('|') || /\|.*\|/.test(trimmed))
}

function isBlockquoteLine(line: string): boolean {
  return /^\s*>\s?/.test(line)
}

/**
 * 将 Markdown 拆分为原子块单元，严格保持围栏代码块、Markdown 表格、列表和引用块完整不被截断。
 */
export function splitMarkdownUnits(markdown: string): MarkdownUnit[] {
  const lines = markdown.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n')
  const units: MarkdownUnit[] = []
  let i = 0

  while (i < lines.length) {
    const line = lines[i]!
    const trimmed = line.trim()
    if (!trimmed) {
      i++
      continue
    }

    // 1. Fenced code block
    const fenceMatch = /^(`{3,}|~{3,})/.exec(trimmed)
    if (fenceMatch) {
      const fence = fenceMatch[1]!
      const buf = [line]
      i++
      while (i < lines.length) {
        buf.push(lines[i]!)
        if (lines[i]!.trim().startsWith(fence)) {
          i++
          break
        }
        i++
      }
      const raw = buf.join('\n')
      units.push({ kind: 'content', raw, plain: stripMarkdownFormatting(raw) })
      continue
    }

    // 2. Heading
    if (isHeadingLine(line)) {
      units.push({ kind: 'heading', raw: line, plain: stripMarkdownFormatting(line) })
      i++
      continue
    }

    // 3. Standalone bold subheading line
    if (isSubheadingLine(line)) {
      units.push({ kind: 'subheading', raw: line, plain: stripMarkdownFormatting(line) })
      i++
      continue
    }

    // 4. Markdown table
    if (isTableLine(line) && i + 1 < lines.length && /^\s*\|?[\s:-]+\|[\s|:-]*$/.test(lines[i + 1]!)) {
      const buf = [line, lines[i + 1]!]
      i += 2
      while (i < lines.length && lines[i]!.trim() && isTableLine(lines[i]!)) {
        buf.push(lines[i]!)
        i++
      }
      const raw = buf.join('\n')
      units.push({ kind: 'content', raw, plain: stripMarkdownFormatting(raw) })
      continue
    }

    // 5. Blockquote
    if (isBlockquoteLine(line)) {
      const buf = [line]
      i++
      while (i < lines.length && isBlockquoteLine(lines[i]!)) {
        buf.push(lines[i]!)
        i++
      }
      const raw = buf.join('\n')
      units.push({ kind: 'content', raw, plain: stripMarkdownFormatting(raw) })
      continue
    }

    // 6. Contiguous list block
    if (isListLine(line)) {
      const buf = [line]
      i++
      while (i < lines.length) {
        const next = lines[i]!
        const nextTrim = next.trim()
        if (!nextTrim) {
          // Allow single blank line inside a loose list only if the next non-empty line continues the list
          if (i + 1 < lines.length && isListLine(lines[i + 1]!)) {
            buf.push(next)
            i++
            continue
          }
          break
        }
        if (isListLine(next) || /^\s{2,}\S/.test(next)) {
          buf.push(next)
          i++
          continue
        }
        break
      }
      const raw = buf.join('\n')
      units.push({ kind: 'content', raw, plain: stripMarkdownFormatting(raw) })
      continue
    }

    // 7. Regular paragraph
    const buf = [line]
    i++
    while (i < lines.length) {
      const next = lines[i]!
      const nextTrim = next.trim()
      if (
        !nextTrim ||
        isHeadingLine(next) ||
        isSubheadingLine(next) ||
        /^(`{3,}|~{3,})/.test(nextTrim) ||
        isListLine(next) ||
        isBlockquoteLine(next) ||
        (isTableLine(next) && i + 1 < lines.length && /^\s*\|?[\s:-]+\|[\s|:-]*$/.test(lines[i + 1]!))
      ) {
        break
      }
      buf.push(next)
      i++
    }
    const raw = buf.join('\n')
    units.push({ kind: 'content', raw, plain: stripMarkdownFormatting(raw) })
  }

  return units
}

function parsePageBounds(pageRange?: string, images?: ResourceBlockImageVO[]): [number, number] | null {
  const nums: number[] = []
  if (pageRange) {
    const matches = pageRange.match(PAGE_NUMBER_RE) ?? []
    for (const m of matches) {
      const n = Number.parseInt(m, 10)
      if (Number.isFinite(n)) nums.push(n)
    }
  }
  if (images?.length) {
    for (const img of images) {
      if (typeof img.pageNo === 'number' && Number.isFinite(img.pageNo)) {
        nums.push(img.pageNo)
      }
    }
  }
  if (!nums.length) return null
  return [Math.min(...nums), Math.max(...nums)]
}

function buildAnchors(units: MarkdownUnit[]): AnchorInfo[] {
  const anchors: AnchorInfo[] = []
  let currentHeading = ''
  let currentSubheading = ''
  let sectionBuffer: string[] = []

  for (let i = 0; i < units.length; i++) {
    const unit = units[i]!
    if (unit.kind === 'heading') {
      currentHeading = unit.plain
      currentSubheading = ''
      sectionBuffer = [unit.plain]
      continue
    }
    if (unit.kind === 'subheading') {
      currentSubheading = unit.plain
      sectionBuffer.push(unit.plain)
      continue
    }
    sectionBuffer.push(unit.plain)
    const headingText = [currentHeading, currentSubheading].filter(Boolean).join(' ')
    const sectionText = sectionBuffer.join(' ')
    anchors.push({
      unitIndex: i,
      ownText: unit.plain,
      headingText,
      sectionText,
      hasVisualCue: VISUAL_CUE_RE.test(unit.plain),
      progress: (i + 1) / Math.max(1, units.length),
      terms: new Set(extractTechnicalTerms(unit.plain, false)),
      headingTerms: new Set(extractTechnicalTerms(headingText, false)),
      sectionTerms: new Set(extractTechnicalTerms(sectionText, false)),
    })
  }

  // Fallback if markdown contained only headings without body paragraphs
  if (!anchors.length && units.length) {
    const lastIdx = units.length - 1
    const lastText = units[lastIdx]!.plain
    anchors.push({
      unitIndex: lastIdx,
      ownText: lastText,
      headingText: lastText,
      sectionText: lastText,
      hasVisualCue: false,
      progress: 1,
      terms: new Set(extractTechnicalTerms(lastText, false)),
      headingTerms: new Set(extractTechnicalTerms(lastText, false)),
      sectionTerms: new Set(extractTechnicalTerms(lastText, false)),
    })
  }

  return anchors
}

function placeImagesInMarkdownChunk(
  markdownChunk: string,
  images: ResourceBlockImageVO[],
  pageBounds: [number, number] | null,
): Array<{ type: 'markdown'; raw: string } | { type: 'figures'; images: ResourceBlockImageVO[] }> {
  const trimmed = markdownChunk.trim()
  if (!trimmed) {
    return images.length ? [{ type: 'figures', images }] : []
  }
  if (!images.length) {
    return [{ type: 'markdown', raw: markdownChunk }]
  }

  const units = splitMarkdownUnits(markdownChunk)
  if (!units.length) {
    return [{ type: 'figures', images }]
  }

  const anchors = buildAnchors(units)
  const docCount = anchors.length

  // Compute in-block document frequency so block-common words (e.g. "进程") don't drown out specific terms (e.g. "PSW", "task_struct")
  const dfMap = new Map<string, number>()
  for (const anchor of anchors) {
    const combined = new Set([...anchor.terms, ...anchor.headingTerms])
    for (const t of combined) {
      dfMap.set(t, (dfMap.get(t) ?? 0) + 1)
    }
  }

  const sortedImages = [...images].sort((a, b) => {
    const pa = a.pageNo ?? Number.MAX_SAFE_INTEGER
    const pb = b.pageNo ?? Number.MAX_SAFE_INTEGER
    if (pa !== pb) return pa - pb
    return a.storedFileId - b.storedFileId
  })

  const placements = new Map<number, ResourceBlockImageVO[]>()
  let prevAnchorIdx = -1

  for (let imgIdx = 0; imgIdx < sortedImages.length; imgIdx++) {
    const img = sortedImages[imgIdx]!
    const captionTerms = extractTechnicalTerms(img.caption ?? '', true)
    const hasPageBounds = pageBounds !== null && pageBounds[1] > pageBounds[0] && typeof img.pageNo === 'number'
    const pageProgress = hasPageBounds
      ? Math.max(0, Math.min(1, (img.pageNo! - pageBounds![0]) / (pageBounds![1] - pageBounds![0])))
      : sortedImages.length === 1
        ? 0.5
        : (imgIdx + 0.5) / sortedImages.length

    let bestAnchorIdx = anchors.length - 1
    let bestScore = -Infinity

    for (let aIdx = 0; aIdx < anchors.length; aIdx++) {
      const anchor = anchors[aIdx]!
      let semanticScore = 0

      for (const term of captionTerms) {
        const isAscii = /^[a-z0-9_.-]+$/.test(term)
        const df = dfMap.get(term) ?? 1
        const idf = Math.log((docCount + 1.5) / (df + 0.5)) + 0.6
        const baseWeight = isAscii ? 3.2 : term.length >= 4 ? 2.4 : term.length === 3 ? 1.8 : 1.1

        if (anchor.terms.has(term)) {
          semanticScore += baseWeight * idf * 1.4
        } else if (anchor.headingTerms.has(term)) {
          semanticScore += baseWeight * idf * 1.15
        } else if (anchor.sectionTerms.has(term)) {
          semanticScore += baseWeight * idf * 0.45
        }
      }

      if (anchor.hasVisualCue && semanticScore > 0) {
        semanticScore += 3.5
      }

      const proximityScore = (1 - Math.abs(pageProgress - anchor.progress)) * (hasPageBounds ? 2.6 : 1.4)
      const orderPenalty = prevAnchorIdx >= 0 && aIdx < prevAnchorIdx ? -2.0 : 0
      const total = semanticScore + proximityScore + orderPenalty

      if (total > bestScore) {
        bestScore = total
        bestAnchorIdx = aIdx
      }
    }

    prevAnchorIdx = Math.max(prevAnchorIdx, bestAnchorIdx)
    const targetUnitIdx = anchors[bestAnchorIdx]!.unitIndex
    const bucket = placements.get(targetUnitIdx) ?? []
    bucket.push(img)
    placements.set(targetUnitIdx, bucket)
  }

  const out: Array<{ type: 'markdown'; raw: string } | { type: 'figures'; images: ResourceBlockImageVO[] }> = []
  let mdBuffer: string[] = []

  const flushMd = () => {
    if (!mdBuffer.length) return
    out.push({ type: 'markdown', raw: mdBuffer.join('\n\n') })
    mdBuffer = []
  }

  for (let uIdx = 0; uIdx < units.length; uIdx++) {
    mdBuffer.push(units[uIdx]!.raw)
    const placed = placements.get(uIdx)
    if (placed?.length) {
      flushMd()
      out.push({ type: 'figures', images: placed })
    }
  }
  flushMd()
  return out
}

function buildImageLookup(images: ResourceBlockImageVO[]): Map<string, ResourceBlockImageVO> {
  const map = new Map<string, ResourceBlockImageVO>()
  images.forEach((img, idx) => {
    if (img.assetKey) {
      map.set(img.assetKey.trim().toUpperCase(), img)
    }
    const fallbackKey = `IMG_${idx + 1}`
    if (!map.has(fallbackKey)) {
      map.set(fallbackKey, img)
    }
  })
  return map
}

/**
 * 将讲义板块的正文 Markdown 与受控配图融合为有序图文混排流：
 * 1. 若正文含显式插图标记（[[图:IMG_k]] / [[FIG:IMG_k]] / [文档图片 IMG_k ...]），直接在标记处插入对应配图；
 * 2. 对未在正文中显式标注位置的配图（含全部存量已发布讲义），按图注关键词与页码进度自动对齐到对应讲解段落/子节下方，不再统一堆放在节末。
 */
export function buildBlockContentFlow(
  markdown: string | undefined | null,
  images: ResourceBlockImageVO[] | undefined | null,
  pageRange?: string | null,
  options?: RenderReaderMarkdownOptions,
): ContentFlowSegment[] {
  const validImages = (images ?? []).filter((img): img is ResourceBlockImageVO => Boolean(img && img.storedFileId))
  const rawMd = (markdown ?? '').trim()

  if (!rawMd) {
    return validImages.length ? [{ type: 'figures', images: validImages }] : []
  }
  if (!validImages.length) {
    const html = renderReaderMarkdown(rawMd, options)
    return html ? [{ type: 'markdown', html }] : []
  }

  const lookup = buildImageLookup(validImages)
  const placedIds = new Set<number>()
  const rawPieces: Array<{ type: 'markdown'; raw: string } | { type: 'figures'; images: ResourceBlockImageVO[] }> = []

  EXPLICIT_FIGURE_MARKER_RE.lastIndex = 0
  let lastIndex = 0
  let match: RegExpExecArray | null

  while ((match = EXPLICIT_FIGURE_MARKER_RE.exec(rawMd)) !== null) {
    const before = rawMd.slice(lastIndex, match.index)
    if (before.trim()) {
      rawPieces.push({ type: 'markdown', raw: before })
    }
    const key = (match[1] || match[2] || match[3] || match[4] || match[5] || match[6] || '').trim().toUpperCase()
    const matchedImage = key ? lookup.get(key) : undefined
    if (matchedImage && !placedIds.has(matchedImage.storedFileId)) {
      placedIds.add(matchedImage.storedFileId)
      rawPieces.push({ type: 'figures', images: [matchedImage] })
    }
    lastIndex = match.index + match[0].length
  }

  const tail = rawMd.slice(lastIndex)
  if (tail.trim()) {
    rawPieces.push({ type: 'markdown', raw: tail })
  }

  const unplaced = validImages.filter((img) => !placedIds.has(img.storedFileId))
  const pageBounds = parsePageBounds(pageRange ?? undefined, validImages)

  let finalPieces: Array<{ type: 'markdown'; raw: string } | { type: 'figures'; images: ResourceBlockImageVO[] }>

  if (placedIds.size === 0) {
    // 整段均无显式图位标记（含全部存量讲义）：直接在全文内按语义+页码精准对齐插图
    finalPieces = placeImagesInMarkdownChunk(rawMd, unplaced, pageBounds)
  } else if (unplaced.length > 0) {
    // 部分显式标记、部分未标记：将未标记图片智能插入到最后一个足够长的正文段落中（或合并到纯正文块）
    const mdPieceIndices = rawPieces
      .map((p, idx) => (p.type === 'markdown' ? idx : -1))
      .filter((idx) => idx >= 0)
    if (mdPieceIndices.length > 0) {
      const targetIdx = mdPieceIndices[mdPieceIndices.length - 1]!
      const targetPiece = rawPieces[targetIdx] as { type: 'markdown'; raw: string }
      const expanded = placeImagesInMarkdownChunk(targetPiece.raw, unplaced, pageBounds)
      finalPieces = [
        ...rawPieces.slice(0, targetIdx),
        ...expanded,
        ...rawPieces.slice(targetIdx + 1),
      ]
    } else {
      finalPieces = [...rawPieces, { type: 'figures', images: unplaced }]
    }
  } else {
    finalPieces = rawPieces
  }

  // Merge adjacent pieces of the same type and render Markdown via DOMPurify-sanitized renderer
  const merged: ContentFlowSegment[] = []
  for (const piece of finalPieces) {
    if (piece.type === 'markdown') {
      const html = renderReaderMarkdown(piece.raw, options)
      if (!html) continue
      const prev = merged[merged.length - 1]
      if (prev && prev.type === 'markdown') {
        prev.html = `${prev.html}\n${html}`
      } else {
        merged.push({ type: 'markdown', html })
      }
    } else if (piece.images.length) {
      const prev = merged[merged.length - 1]
      if (prev && prev.type === 'figures') {
        prev.images = [...prev.images, ...piece.images]
      } else {
        merged.push({ type: 'figures', images: [...piece.images] })
      }
    }
  }

  return merged
}
