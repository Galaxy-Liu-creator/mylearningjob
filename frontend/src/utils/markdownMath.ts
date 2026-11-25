import { Marked } from 'marked'
import DOMPurify from 'dompurify'
import katex from 'katex'

interface MathSlot {
  token: string
  tex: string
  displayMode: boolean
}

const markdownEngine = new Marked({
  gfm: true,
  breaks: false,
})

const LATEX_COMMAND_RE =
  /\\(?:text|textbf|textit|textrm|mathrm|mathbf|mathit|mathbb|mathcal|frac|dfrac|tfrac|cfrac|sum|prod|int|iint|iiint|oint|sqrt|lim|log|ln|lg|exp|sin|cos|tan|cot|sec|csc|arcsin|arccos|arctan|max|min|sup|inf|arg|det|dim|gcd|hom|ker|Pr|alpha|beta|gamma|delta|epsilon|varepsilon|zeta|eta|theta|vartheta|iota|kappa|lambda|mu|nu|xi|pi|rho|sigma|tau|upsilon|phi|varphi|chi|psi|omega|Gamma|Delta|Theta|Lambda|Xi|Pi|Sigma|Upsilon|Phi|Psi|Omega|times|cdot|cdots|ldots|dots|div|pm|mp|le|leq|ge|geq|ne|neq|approx|equiv|sim|simeq|cong|propto|infty|partial|nabla|forall|exists|in|notin|subset|subseteq|supset|supseteq|cup|cap|setminus|emptyset|varnothing|to|rightarrow|leftarrow|Rightarrow|Leftarrow|leftrightarrow|Leftrightarrow|mapsto|iff|implies|land|lor|lnot|neg|oplus|otimes|perp|parallel|angle|triangle|degree|circ|left|right|big|Big|bigg|Bigg|begin|end|overline|underline|bar|hat|tilde|vec|dot|ddot|binom|choose|pmod|bmod|mid|parallel|quad|qquad)\b/

const TOP_LEVEL_ENV_RE =
  /^\\begin\{(equation\*?|align\*?|aligned|gather\*?|gathered|multline\*?|cases|bmatrix|pmatrix|vmatrix|matrix|array)\}([\s\S]*?)\\end\{\1\}/

const SAFE_URL_PROTOCOLS = new Set(['http:', 'https:', 'mailto:'])

const KATEX_PURIFY_CONFIG = {
  USE_PROFILES: {
    html: true,
    mathMl: true,
    svg: true,
    svgFilters: false,
  },
  ADD_TAGS: ['semantics', 'annotation'],
  ADD_ATTR: ['encoding', 'xmlns', 'display', 'aria-hidden', 'focusable', 'role', 'style', 'viewBox', 'preserveAspectRatio'],
}

function isEscaped(src: string, index: number): boolean {
  let backslashes = 0
  let p = index - 1
  while (p >= 0 && src[p] === '\\') {
    backslashes++
    p--
  }
  return backslashes % 2 === 1
}

function isWhitespace(ch: string | undefined): boolean {
  return ch === ' ' || ch === '\t' || ch === '\n' || ch === '\r'
}

function isDigit(ch: string | undefined): boolean {
  return ch !== undefined && ch >= '0' && ch <= '9'
}

function stripBlockquotePrefix(tex: string, bqPrefix: string): string {
  if (!bqPrefix) return tex
  return tex
    .split('\n')
    .map((line) => line.replace(/^\s*(?:>\s?)+/, ''))
    .join('\n')
}

function readLinePrefix(src: string, lineStart: number): {
  contentStart: number
  bqPrefix: string
} {
  let pos = lineStart
  while (pos < src.length && pos - lineStart < 3 && src[pos] === ' ') {
    pos++
  }
  let bqEnd = pos
  while (bqEnd < src.length && src[bqEnd] === '>') {
    bqEnd++
    if (src[bqEnd] === ' ') bqEnd++
    while (bqEnd < src.length && src[bqEnd] === ' ' && bqEnd - pos < 12) {
      if (src[bqEnd + 1] === '>') {
        bqEnd++
      } else {
        break
      }
    }
  }
  if (bqEnd > pos) {
    return {
      contentStart: bqEnd,
      bqPrefix: src.slice(lineStart, bqEnd),
    }
  }
  return { contentStart: pos, bqPrefix: '' }
}

function isFenceLineAt(src: string, lineStart: number): { char: string; len: number } | null {
  const { contentStart } = readLinePrefix(src, lineStart)
  const ch = src[contentStart]
  if (ch !== '`' && ch !== '~') return null
  let end = contentStart
  while (end < src.length && src[end] === ch) {
    end++
  }
  const len = end - contentStart
  if (len < 3) return null
  // Backtick info strings cannot contain backticks per CommonMark
  if (ch === '`') {
    const lineEnd = src.indexOf('\n', end)
    const rest = src.slice(end, lineEnd === -1 ? src.length : lineEnd)
    if (rest.includes('`')) return null
  }
  return { char: ch, len }
}

function isClosingFenceLine(src: string, lineStart: number, fenceChar: string, fenceLen: number): boolean {
  const { contentStart } = readLinePrefix(src, lineStart)
  if (src[contentStart] !== fenceChar) return false
  let end = contentStart
  while (end < src.length && src[end] === fenceChar) {
    end++
  }
  if (end - contentStart < fenceLen) return false
  const lineEnd = src.indexOf('\n', end)
  const rest = src.slice(end, lineEnd === -1 ? src.length : lineEnd)
  return /^[ \t]*$/.test(rest)
}

function isStandaloneOnLine(src: string, openIndex: number, closeEnd: number): {
  standalone: boolean
  bqPrefix: string
  indent: string
} {
  const lineStart = src.lastIndexOf('\n', openIndex - 1) + 1
  const { contentStart, bqPrefix } = readLinePrefix(src, lineStart)
  const before = src.slice(contentStart, openIndex)
  if (!/^[ \t]*$/.test(before)) {
    return { standalone: false, bqPrefix, indent: '' }
  }
  const lineEnd = src.indexOf('\n', closeEnd)
  const after = src.slice(closeEnd, lineEnd === -1 ? src.length : lineEnd)
  const indent = bqPrefix ? '' : src.slice(lineStart, openIndex)
  return { standalone: /^[ \t]*$/.test(after), bqPrefix, indent }
}

function findUnescapedDelimiter(
  src: string,
  from: number,
  delimiter: string,
  allowNewline: boolean,
): number {
  let pos = from
  while (pos < src.length) {
    if (src[pos] === '\n') {
      if (!allowNewline) return -1
      // Stop before a fenced code block to avoid swallowing code when a delimiter is unclosed
      if (isFenceLineAt(src, pos + 1)) return -1
    }
    if (src.startsWith(delimiter, pos) && !isEscaped(src, pos)) {
      return pos
    }
    pos++
  }
  return -1
}

function findInlineDollarClose(src: string, from: number): number {
  let pos = from
  while (pos < src.length) {
    const ch = src[pos]
    if (ch === '\n') return -1
    if (ch === '$' && !isEscaped(src, pos)) {
      // Closing $ cannot be preceded by whitespace or followed by digit or another $
      if (pos > from && !isWhitespace(src[pos - 1]) && !isDigit(src[pos + 1]) && src[pos + 1] !== '$') {
        return pos
      }
      // If followed by $, skip the pair so we don't partially split $$
      if (src[pos + 1] === '$') {
        return -1
      }
    }
    pos++
  }
  return -1
}

function appendStandalonePlaceholder(
  out: string,
  token: string,
  bqPrefix: string,
  indent = '',
): string {
  const trimmedTail = out.replace(/[ \t]+$/, '')
  if (bqPrefix) {
    // Keep blockquote continuity
    const needsLead = trimmedTail.length > 0 && !trimmedTail.endsWith('\n')
    return (needsLead ? `${trimmedTail}\n` : trimmedTail) + `${bqPrefix}\n${bqPrefix}${token}\n${bqPrefix}\n`
  }
  // Keep up to 3 leading spaces so list-item continuations stay inside <li> without becoming code blocks
  const safeIndent = indent.length <= 3 ? indent : ''
  if (!trimmedTail) {
    return `${safeIndent}${token}\n\n`
  }
  if (trimmedTail.endsWith('\n\n')) {
    return `${trimmedTail}${safeIndent}${token}\n\n`
  }
  if (trimmedTail.endsWith('\n')) {
    return `${trimmedTail}\n${safeIndent}${token}\n\n`
  }
  return `${trimmedTail}\n\n${safeIndent}${token}\n\n`
}

function extractMathExpressions(rawSource: string): {
  markdown: string
  slots: Map<string, MathSlot>
  prefix: string
} {
  const src = rawSource.replace(/\r\n?/g, '\n')
  let prefix = 'EAMATHSLOT'
  while (src.includes(prefix)) {
    prefix += 'X'
  }

  const slots = new Map<string, MathSlot>()
  let out = ''
  let i = 0
  let slotSeq = 0

  const addSlot = (tex: string, displayMode: boolean): string => {
    const token = `${prefix}${displayMode ? 'B' : 'I'}${slotSeq++}END`
    slots.set(token, { token, tex, displayMode })
    return token
  }

  while (i < src.length) {
    const atLineStart = i === 0 || src[i - 1] === '\n'

    // 1. Protect fenced code blocks (``` or ~~~)
    if (atLineStart) {
      const fence = isFenceLineAt(src, i)
      if (fence) {
        const firstNewline = src.indexOf('\n', i)
        if (firstNewline === -1) {
          out += src.slice(i)
          break
        }
        let cursor = firstNewline + 1
        let blockEnd = src.length
        while (cursor <= src.length) {
          if (isClosingFenceLine(src, cursor, fence.char, fence.len)) {
            const closeNl = src.indexOf('\n', cursor)
            blockEnd = closeNl === -1 ? src.length : closeNl + 1
            break
          }
          const nextNl = src.indexOf('\n', cursor)
          if (nextNl === -1) {
            blockEnd = src.length
            break
          }
          cursor = nextNl + 1
        }
        out += src.slice(i, blockEnd)
        i = blockEnd
        continue
      }

      // 1b. Standalone bracket line containing explicit LaTeX commands: `[ T_i = \frac{...} ]`
      //     (Tolerance fallback when a model omits the outer backslashes of \[...\])
      const { contentStart, bqPrefix } = readLinePrefix(src, i)
      if (src[contentStart] === '[') {
        const lineEnd = src.indexOf('\n', contentStart)
        const rawLine = src.slice(contentStart, lineEnd === -1 ? src.length : lineEnd)
        const trimmedLine = rawLine.trim()
        if (
          trimmedLine.length >= 4 &&
          trimmedLine.startsWith('[') &&
          trimmedLine.endsWith(']') &&
          !trimmedLine.startsWith('[[')
        ) {
          const inner = trimmedLine.slice(1, -1).trim()
          // Avoid markdown link/reference definitions like `[foo]: url` or `[1] text`
          if (inner && LATEX_COMMAND_RE.test(inner)) {
            const token = addSlot(inner, true)
            out = appendStandalonePlaceholder(out, token, bqPrefix)
            i = lineEnd === -1 ? src.length : lineEnd + 1
            continue
          }
        }
      }

      // 1c. Standalone top-level LaTeX math environment `\begin{align}...\end{align}`
      if (src.startsWith('\\begin{', contentStart)) {
        const envMatch = TOP_LEVEL_ENV_RE.exec(src.slice(contentStart))
        if (envMatch) {
          const fullEnv = envMatch[0]
          const closeEnd = contentStart + fullEnv.length
          const lineEnd = src.indexOf('\n', closeEnd)
          const trailing = src.slice(closeEnd, lineEnd === -1 ? src.length : lineEnd)
          if (/^[ \t]*$/.test(trailing)) {
            const cleanTex = stripBlockquotePrefix(fullEnv, bqPrefix).trim()
            const token = addSlot(cleanTex, true)
            out = appendStandalonePlaceholder(out, token, bqPrefix)
            i = lineEnd === -1 ? src.length : lineEnd + 1
            continue
          }
        }
      }
    }

    const ch = src[i]

    // 2. Protect inline code spans (`...`, ``...``, etc.)
    if (ch === '`') {
      let tickEnd = i
      while (tickEnd < src.length && src[tickEnd] === '`') {
        tickEnd++
      }
      const tickLen = tickEnd - i
      let search = tickEnd
      let closeStart = -1
      while (search < src.length) {
        const nextTick = src.indexOf('`', search)
        if (nextTick === -1) break
        let runEnd = nextTick
        while (runEnd < src.length && src[runEnd] === '`') {
          runEnd++
        }
        if (runEnd - nextTick === tickLen) {
          closeStart = nextTick
          break
        }
        search = runEnd
      }
      if (closeStart !== -1) {
        out += src.slice(i, closeStart + tickLen)
        i = closeStart + tickLen
      } else {
        out += src.slice(i, tickEnd)
        i = tickEnd
      }
      continue
    }

    // 3. Display math: \[ ... \]
    if (ch === '\\' && src[i + 1] === '[' && !isEscaped(src, i)) {
      const closePos = findUnescapedDelimiter(src, i + 2, '\\]', true)
      if (closePos !== -1) {
        const { standalone, bqPrefix, indent } = isStandaloneOnLine(src, i, closePos + 2)
        const rawTex = stripBlockquotePrefix(src.slice(i + 2, closePos), bqPrefix).trim()
        if (rawTex) {
          const token = addSlot(rawTex, true)
          if (standalone) {
            const lineStart = src.lastIndexOf('\n', i - 1) + 1
            // Remove leading indentation/prefix already copied for this line
            const copiedOnThisLine = i - lineStart
            if (copiedOnThisLine > 0 && out.endsWith(src.slice(lineStart, i))) {
              out = out.slice(0, out.length - copiedOnThisLine)
            }
            out = appendStandalonePlaceholder(out, token, bqPrefix, indent)
            const nextNl = src.indexOf('\n', closePos + 2)
            i = nextNl === -1 ? src.length : nextNl + 1
          } else {
            out += token
            i = closePos + 2
          }
          continue
        }
      }
    }

    // 4. Inline math: \( ... \)
    if (ch === '\\' && src[i + 1] === '(' && !isEscaped(src, i)) {
      const closePos = findUnescapedDelimiter(src, i + 2, '\\)', true)
      if (closePos !== -1) {
        const inner = src.slice(i + 2, closePos)
        // Guard against unclosed inline \( swallowing multiple paragraphs
        if (!inner.includes('\n\n') && inner.trim()) {
          const token = addSlot(inner.trim(), false)
          out += token
          i = closePos + 2
          continue
        }
      }
    }

    // 5. Display math: $$ ... $$
    if (ch === '$' && src[i + 1] === '$' && !isEscaped(src, i)) {
      const closePos = findUnescapedDelimiter(src, i + 2, '$$', true)
      if (closePos !== -1) {
        const { standalone, bqPrefix, indent } = isStandaloneOnLine(src, i, closePos + 2)
        const rawTex = stripBlockquotePrefix(src.slice(i + 2, closePos), bqPrefix).trim()
        if (rawTex) {
          const token = addSlot(rawTex, true)
          if (standalone) {
            const lineStart = src.lastIndexOf('\n', i - 1) + 1
            const copiedOnThisLine = i - lineStart
            if (copiedOnThisLine > 0 && out.endsWith(src.slice(lineStart, i))) {
              out = out.slice(0, out.length - copiedOnThisLine)
            }
            out = appendStandalonePlaceholder(out, token, bqPrefix, indent)
            const nextNl = src.indexOf('\n', closePos + 2)
            i = nextNl === -1 ? src.length : nextNl + 1
          } else {
            out += token
            i = closePos + 2
          }
          continue
        }
      }
    }

    // 6. Inline math: $ ... $ (Pandoc tex_math_dollars heuristics to avoid currency $100)
    if (
      ch === '$' &&
      src[i + 1] !== '$' &&
      !isEscaped(src, i) &&
      !isDigit(src[i - 1]) &&
      !isWhitespace(src[i + 1])
    ) {
      const closePos = findInlineDollarClose(src, i + 1)
      if (closePos !== -1) {
        const inner = src.slice(i + 1, closePos).trim()
        if (inner) {
          const token = addSlot(inner, false)
          out += token
          i = closePos + 1
          continue
        }
      }
    }

    out += ch
    i++
  }

  return { markdown: out, slots, prefix }
}

function renderKatexSafe(tex: string, displayMode: boolean): string {
  const rendered = katex.renderToString(tex, {
    displayMode,
    throwOnError: false,
    strict: 'ignore',
    trust: false,
    maxExpand: 1000,
    maxSize: 50,
    output: 'htmlAndMathml',
  })
  return DOMPurify.sanitize(rendered, KATEX_PURIFY_CONFIG)
}

function sanitizeHref(anchor: HTMLAnchorElement): void {
  const rawHref = (anchor.getAttribute('href') ?? '').trim()
  if (!rawHref) {
    anchor.removeAttribute('href')
    return
  }
  try {
    const parsed = new URL(rawHref, 'https://example.invalid')
    if (!SAFE_URL_PROTOCOLS.has(parsed.protocol)) {
      anchor.removeAttribute('href')
      return
    }
  } catch {
    anchor.removeAttribute('href')
    return
  }
  anchor.setAttribute('target', '_blank')
  anchor.setAttribute('rel', 'noopener noreferrer')
}

function postProcessHtml(sanitizedHtml: string, slots: Map<string, MathSlot>, prefix: string): string {
  if (typeof document === 'undefined') {
    return sanitizedHtml
  }

  const template = document.createElement('template')
  template.innerHTML = sanitizedHtml
  const root = template.content

  // 1. Harden links
  for (const anchor of Array.from(root.querySelectorAll('a'))) {
    sanitizeHref(anchor)
  }

  // 2. Wrap tables in scrollable bordered container
  for (const table of Array.from(root.querySelectorAll('table'))) {
    if (table.parentElement?.classList.contains('md-table-wrap')) continue
    const wrap = document.createElement('div')
    wrap.className = 'md-table-wrap'
    table.classList.add('md-table')
    table.parentNode?.insertBefore(wrap, table)
    wrap.appendChild(table)
  }

  // 3. Hydrate math placeholders safely via DOM traversal (never inside code/pre)
  if (slots.size > 0) {
    const tokenRe = new RegExp(`${prefix}[BI]\\d+END`, 'g')

    // 3a. Promote paragraphs that contain solely a single display-math token to <div class="md-math-block">
    for (const p of Array.from(root.querySelectorAll('p'))) {
      const text = (p.textContent ?? '').trim()
      const slot = slots.get(text)
      if (slot && slot.displayMode && p.childNodes.length === 1 && p.firstChild?.nodeType === Node.TEXT_NODE) {
        const blockEl = document.createElement('div')
        blockEl.className = 'md-math-block'
        blockEl.innerHTML = renderKatexSafe(slot.tex, true)
        p.replaceWith(blockEl)
      }
    }

    // 3b. Replace remaining inline / nested math tokens inside text nodes
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT)
    const textNodes: Text[] = []
    let current = walker.nextNode()
    while (current) {
      const textNode = current as Text
      const parentEl = textNode.parentElement
      if (
        textNode.nodeValue &&
        textNode.nodeValue.includes(prefix) &&
        !parentEl?.closest('code, pre')
      ) {
        textNodes.push(textNode)
      }
      current = walker.nextNode()
    }

    for (const textNode of textNodes) {
      const value = textNode.nodeValue ?? ''
      tokenRe.lastIndex = 0
      let lastIdx = 0
      let match: RegExpExecArray | null
      const frag = document.createDocumentFragment()
      let replaced = false

      while ((match = tokenRe.exec(value)) !== null) {
        const slot = slots.get(match[0])
        if (!slot) continue
        replaced = true
        if (match.index > lastIdx) {
          frag.appendChild(document.createTextNode(value.slice(lastIdx, match.index)))
        }
        const holder = document.createElement('span')
        holder.className = slot.displayMode ? 'md-math-block-inline' : 'md-math-inline'
        holder.innerHTML = renderKatexSafe(slot.tex, slot.displayMode)
        frag.appendChild(holder)
        lastIdx = match.index + match[0].length
      }

      if (replaced) {
        if (lastIdx < value.length) {
          frag.appendChild(document.createTextNode(value.slice(lastIdx)))
        }
        textNode.parentNode?.replaceChild(frag, textNode)
      }
    }
  }

  return template.innerHTML
}

export function renderAssistantMarkdown(text: string): string {
  if (!text) return ''
  const { markdown, slots, prefix } = extractMathExpressions(text)
  const rawHtml = markdownEngine.parse(markdown, { async: false }) as string
  const sanitized = DOMPurify.sanitize(rawHtml, {
    ADD_ATTR: ['align'],
  })
  return postProcessHtml(sanitized, slots, prefix)
}
