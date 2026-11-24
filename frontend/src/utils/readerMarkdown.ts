import { marked } from 'marked'
import DOMPurify from 'dompurify'

const SAFE_MARKDOWN_TAGS = [
  'p', 'br', 'strong', 'em', 'code', 'pre', 'blockquote',
  'ul', 'ol', 'li', 'h1', 'h2', 'h3', 'h4', 'h5', 'hr',
  'table', 'thead', 'tbody', 'tr', 'th', 'td', 'del', 'sup', 'sub',
]

const LEAKED_IMAGE_LINE_RE = /^\s*(?:\[文档图片\s+IMG_\d+[^\]]*\]|\[\[(?:图|FIG)\s*[:：]\s*IMG_\d+\s*\]\]|\[图\s*[:：]\s*IMG_\d+\])\s*$/gim
const LEAKED_IMAGE_INLINE_RE = /\s*(?:\[文档图片\s+IMG_\d+[^\]]*\]|\[\[(?:图|FIG)\s*[:：]\s*IMG_\d+\s*\]\]|\[图\s*[:：]\s*IMG_\d+\])\s*/gi
const PLAIN_KV_RE = /^([^：:\n]{1,20})([：:])\s*([\s\S]*)$/
const SENTENCE_PUNCT_RE = /[。，,；;！？!?]/
const NESTED_BLOCK_SELECTOR = 'ul, ol, table, pre, blockquote, hr, h1, h2, h3, h4, h5'

interface KeyValueParts {
  keyNodes: Node[]
  valNodes: Node[]
  valText: string
}

function getFlatItemSource(li: HTMLElement): HTMLElement | null {
  if (li.querySelector(NESTED_BLOCK_SELECTOR)) {
    return null
  }
  const paragraphs = li.querySelectorAll('p')
  if (paragraphs.length > 1) {
    return null
  }
  if (paragraphs.length === 1) {
    const hasExtraText = Array.from(li.childNodes).some(
      (n) => n !== paragraphs[0] && (n.textContent ?? '').trim().length > 0,
    )
    return hasExtraText ? null : paragraphs[0]
  }
  return li
}

function trimLeadingWhitespace(nodes: Node[]): Node[] {
  const result: Node[] = []
  let trimming = true
  for (const node of nodes) {
    if (trimming && node.nodeType === Node.TEXT_NODE) {
      const trimmed = (node.textContent ?? '').replace(/^\s+/, '')
      if (!trimmed) continue
      node.textContent = trimmed
      trimming = false
    } else if (trimming && node.nodeType === Node.ELEMENT_NODE && (node as HTMLElement).tagName === 'BR') {
      continue
    } else {
      trimming = false
    }
    result.push(node)
  }
  return result
}

function isValidKeyText(key: string): boolean {
  const trimmed = key.trim()
  if (!trimmed || trimmed.length > 24) return false
  if (SENTENCE_PUNCT_RE.test(trimmed)) return false
  if (/^https?$/i.test(trimmed)) return false
  return true
}

function extractKeyValue(source: HTMLElement): KeyValueParts | null {
  const children = Array.from(source.childNodes).filter(
    (node) => node.nodeType !== Node.TEXT_NODE || (node.textContent ?? '').trim().length > 0,
  )
  if (!children.length) return null

  const first = children[0]

  // Pattern A: <strong>Key</strong>：Value  or  <strong>Key：</strong> Value
  if (first.nodeType === Node.ELEMENT_NODE && (first as HTMLElement).tagName === 'STRONG') {
    const rawKey = (first.textContent ?? '').trim()
    const colonInside = rawKey.endsWith('：') || rawKey.endsWith(':')
    const cleanKey = colonInside ? rawKey.slice(0, -1).trim() : rawKey
    if (!isValidKeyText(cleanKey)) return null

    const restNodes = children.slice(1).map((n) => n.cloneNode(true))
    if (!colonInside) {
      const next = restNodes[0]
      if (!next || next.nodeType !== Node.TEXT_NODE) return null
      const text = next.textContent ?? ''
      const match = /^\s*[：:]\s*([\s\S]*)$/.exec(text)
      if (!match || text.trimStart().startsWith('://')) return null
      if (match[1]) {
        next.textContent = match[1]
      } else {
        restNodes.shift()
      }
    }

    const valNodes = trimLeadingWhitespace(restNodes)
    const valText = valNodes.map((n) => n.textContent ?? '').join('').trim()
    if (!valText) return null

    const keyClone = first.cloneNode(true) as HTMLElement
    if (colonInside) {
      keyClone.textContent = cleanKey
    }
    return {
      keyNodes: Array.from(keyClone.childNodes),
      valNodes,
      valText,
    }
  }

  // Pattern B: Plain text "Key：Value"
  if (first.nodeType === Node.TEXT_NODE) {
    const text = (first.textContent ?? '').trimStart()
    const match = PLAIN_KV_RE.exec(text)
    if (!match) return null
    const [, rawKey, sep, afterColon] = match
    if (sep === ':' && afterColon.startsWith('//')) return null
    if (!isValidKeyText(rawKey)) return null

    const restNodes: Node[] = []
    if (afterColon) {
      restNodes.push(document.createTextNode(afterColon))
    }
    for (const sibling of children.slice(1)) {
      restNodes.push(sibling.cloneNode(true))
    }
    const valNodes = trimLeadingWhitespace(restNodes)
    const valText = valNodes.map((n) => n.textContent ?? '').join('').trim()
    if (!valText) return null

    return {
      keyNodes: [document.createTextNode(rawKey.trim())],
      valNodes,
      valText,
    }
  }

  return null
}

function buildKeyValueTable(
  sources: HTMLElement[],
  parsed: (KeyValueParts | null)[],
): HTMLDivElement {
  const wrap = document.createElement('div')
  wrap.className = 'reader-table-wrap'

  const table = document.createElement('table')
  table.className = 'reader-kv-table'

  const tbody = document.createElement('tbody')
  sources.forEach((source, index) => {
    const tr = document.createElement('tr')
    const kv = parsed[index]
    if (kv) {
      const tdKey = document.createElement('td')
      tdKey.className = 'reader-kv-key'
      kv.keyNodes.forEach((node) => tdKey.appendChild(node))

      const tdVal = document.createElement('td')
      tdVal.className = 'reader-kv-val'
      kv.valNodes.forEach((node) => tdVal.appendChild(node))

      tr.appendChild(tdKey)
      tr.appendChild(tdVal)
    } else {
      const tdFull = document.createElement('td')
      tdFull.colSpan = 2
      tdFull.className = 'reader-kv-full'
      Array.from(source.childNodes).forEach((node) => tdFull.appendChild(node.cloneNode(true)))
      tr.appendChild(tdFull)
    }
    tbody.appendChild(tr)
  })

  table.appendChild(tbody)
  wrap.appendChild(table)
  return wrap
}

function buildEnumTable(sources: HTMLElement[], ordered: boolean, cols: number): HTMLDivElement {
  const wrap = document.createElement('div')
  wrap.className = 'reader-table-wrap'

  const table = document.createElement('table')
  table.className = cols >= 3 ? 'reader-enum-table is-cols-3' : 'reader-enum-table is-cols-2'

  const tbody = document.createElement('tbody')
  for (let i = 0; i < sources.length; i += cols) {
    const tr = document.createElement('tr')
    for (let c = 0; c < cols; c++) {
      const itemIdx = i + c
      const td = document.createElement('td')
      if (itemIdx < sources.length) {
        td.className = 'reader-enum-cell'
        if (ordered) {
          const inner = document.createElement('div')
          inner.className = 'reader-enum-inner'
          const num = document.createElement('span')
          num.className = 'reader-enum-idx'
          num.textContent = String(itemIdx + 1)
          const body = document.createElement('span')
          body.className = 'reader-enum-body'
          Array.from(sources[itemIdx].childNodes).forEach((node) => body.appendChild(node.cloneNode(true)))
          inner.appendChild(num)
          inner.appendChild(body)
          td.appendChild(inner)
        } else {
          Array.from(sources[itemIdx].childNodes).forEach((node) => td.appendChild(node.cloneNode(true)))
        }
      } else {
        td.className = 'reader-enum-empty'
        td.setAttribute('aria-hidden', 'true')
      }
      tr.appendChild(td)
    }
    tbody.appendChild(tr)
  }

  table.appendChild(tbody)
  wrap.appendChild(table)
  return wrap
}

function tryConvertListToTable(listEl: HTMLUListElement | HTMLOListElement): HTMLDivElement | null {
  const items = Array.from(listEl.children).filter(
    (child): child is HTMLElement => child.tagName === 'LI',
  )
  if (items.length < 3) return null

  const sources: HTMLElement[] = []
  for (const li of items) {
    const src = getFlatItemSource(li)
    if (!src) return null
    sources.push(src)
  }

  // Rule 1: Key-Value list (>= 3 items, high match ratio, concise values)
  const parsed = sources.map((src) => extractKeyValue(src))
  const matched = parsed.filter((item): item is KeyValueParts => item !== null)
  const requiredRatio = items.length === 3 ? 1 : 0.75
  if (matched.length >= 3 && matched.length / items.length >= requiredRatio) {
    const avgValLen = matched.reduce((sum, item) => sum + item.valText.length, 0) / matched.length
    if (avgValLen <= 140) {
      return buildKeyValueTable(sources, parsed)
    }
  }

  // Rule 2: Large flat enumeration list (>= 5 concise items) -> 2-col or 3-col bordered table
  if (items.length >= 5) {
    const lengths = sources.map((src) => (src.textContent ?? '').trim().length)
    const maxLen = Math.max(...lengths)
    const avgLen = lengths.reduce((sum, len) => sum + len, 0) / lengths.length
    if (avgLen <= 55 && maxLen <= 120) {
      const cols = items.length >= 9 && maxLen <= 16 && avgLen <= 10 ? 3 : 2
      return buildEnumTable(sources, listEl.tagName === 'OL', cols)
    }
  }

  return null
}

/**
 * 渲染讲义 Markdown：
 * 1. 先经 DOMPurify 严格白名单消毒（阻断 XSS）；
 * 2. 再在惰性 DOM 模板中将 h1/h2 规范为 h3、将大篇幅列举与键值对列表结构化为规整边框表格，
 *    并为原生 Markdown 表格套上全宽横向滚动容错容器。
 */
export function renderReaderMarkdown(markdown: string): string {
  const cleaned = markdown
    .replace(LEAKED_IMAGE_LINE_RE, '')
    .replace(LEAKED_IMAGE_INLINE_RE, ' ')
    .trim()

  if (!cleaned) return ''

  const rawHtml = marked.parse(cleaned, { async: false, gfm: true, breaks: false }) as string
  const sanitized = DOMPurify.sanitize(rawHtml, {
    ALLOWED_TAGS: SAFE_MARKDOWN_TAGS,
    ALLOWED_ATTR: ['colspan', 'rowspan', 'align'],
  })

  if (typeof document === 'undefined') {
    return sanitized
  }

  const template = document.createElement('template')
  template.innerHTML = sanitized
  const root = template.content

  // 1. Keep section heading hierarchy semantic (block title is h2 -> inner headings h3+)
  for (const heading of Array.from(root.querySelectorAll('h1, h2'))) {
    const h3 = document.createElement('h3')
    while (heading.firstChild) {
      h3.appendChild(heading.firstChild)
    }
    heading.replaceWith(h3)
  }

  // 2. Auto-frame structured key-value lists and large flat enumerations as bordered tables
  for (const listEl of Array.from(root.querySelectorAll('ul, ol'))) {
    if (listEl.parentElement?.closest('li, table, blockquote')) continue
    const tableWrap = tryConvertListToTable(listEl as HTMLUListElement | HTMLOListElement)
    if (tableWrap) {
      listEl.replaceWith(tableWrap)
    }
  }

  // 3. Wrap native Markdown tables in the unified full-width bordered container
  for (const table of Array.from(root.querySelectorAll('table'))) {
    if (table.parentElement?.classList.contains('reader-table-wrap')) continue
    const wrap = document.createElement('div')
    wrap.className = 'reader-table-wrap'
    table.classList.add('reader-md-table')
    table.parentNode?.insertBefore(wrap, table)
    wrap.appendChild(table)
  }

  return template.innerHTML
}
