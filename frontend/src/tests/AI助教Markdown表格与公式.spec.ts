import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import MarkdownStream from '@/components/MarkdownStream.vue'
import { renderAssistantMarkdown } from '@/utils/markdownMath'

describe('AI 助教 Markdown 表格与公式渲染', () => {
  it('完整渲染用户截图场景：带框线包裹表格 + \\[...\\] 块级公式 + \\(...\\) 行内公式 + 保留 [5] 引用与普通括号', () => {
    const sample = `## 16. 调度算法

进程调度算法又称低级调度算法，是从就绪进程中选择一个并分配 CPU 的算法 [5]。

常见算法（资料外补充具体算法细节）：

| 算法 | 思想 | 特点 |
| --- | --- | --- |
| 先来先服务 FCFS | 按到达顺序调度 | 简单、非抢占；短作业等待久 |
| 高响应比优先 HRRN | 响应比 = (等待时间+运行时间) /运行时间 | 兼顾短作业和等待时间 |
| 时间片轮转 RR | 按时间片轮流执行 | 响应快，适合分时；时间片大小影响性能 |

调度指标 [5]：
\\[ T_i=\\text{完成时刻}-\\text{到达时刻} \\]
\\[ W_i=\\frac{T_i}{\\text{实际运行时间}} \\]

平均周转时间、平均带权周转时间分别对 \\(T_i\\)、\\(W_i\\) 求平均 [5]。实时调度算法见第 17 题。`

    const wrapper = mount(MarkdownStream, { props: { text: sample } })

    // 表格被滚动框容器包裹，且拥有 md-table 类与正确的行列数
    const wrap = wrapper.find('.md-table-wrap')
    expect(wrap.exists()).toBe(true)
    const table = wrap.find('table.md-table')
    expect(table.exists()).toBe(true)
    expect(table.findAll('thead th')).toHaveLength(3)
    expect(table.findAll('tbody tr')).toHaveLength(3)

    // 普通圆括号和引用 [5] 不被误伤
    expect(table.text()).toContain('(等待时间+运行时间)')
    expect(wrapper.text()).toContain('[5]')

    // 两处块级公式成功渲染为 KaTeX 块且保留完整 .katex-html 与 .katex-mathml
    const displayBlocks = wrapper.findAll('.md-math-block')
    expect(displayBlocks).toHaveLength(2)
    expect(displayBlocks[0].find('.katex-display .katex').exists()).toBe(true)
    expect(displayBlocks[0].find('.katex-html').exists()).toBe(true)
    expect(displayBlocks[0].find('.katex-mathml math').exists()).toBe(true)
    expect(displayBlocks[1].find('.mfrac').exists()).toBe(true)
    expect(displayBlocks[1].text()).toContain('实际运行时间')

    // 两处行内公式成功渲染，可见文本与 .katex-html 不应残留裸 TeX 符号
    const inlineMaths = wrapper.findAll('.md-math-inline')
    expect(inlineMaths).toHaveLength(2)
    expect(inlineMaths[0].find('.katex').exists()).toBe(true)
    expect(inlineMaths[1].find('.katex').exists()).toBe(true)
    const visibleHtml = wrapper
      .findAll('.katex-html')
      .map((node) => node.text())
      .join(' ')
    expect(visibleHtml).not.toContain('\\frac')
    expect(visibleHtml).not.toContain('\\text{')
    // 段落中不应残留被 marked 吃掉反斜杠的裸 (T_i) 或 [ T_i=... ]
    const paragraphsText = wrapper
      .findAll('p')
      .map((node) => node.text())
      .join('\n')
    expect(paragraphsText).not.toContain('(T_i)')
    expect(paragraphsText).not.toContain('[ T_i=')
  })

  it('支持 $...$ 与 $$...$$、表格内含竖线的公式、列对齐属性与多行分段函数', () => {
    const sample = `时间复杂度为 $O(n \\log n)$，空间复杂度为 $O(1)$。

$$
f(x) = \\begin{cases}
x^2, & x \\ge 0 \\\\
-x, & x < 0
\\end{cases}
$$

| 指标 | 公式 | 备注 |
| :--- | :---: | ---: |
| 条件概率 | $P(A|B) = \\frac{P(AB)}{P(B)}$ | 右对齐 |
| 绝对误差 | \\(|x - x^*|\\) | 含竖线 |`

    const wrapper = mount(MarkdownStream, { props: { text: sample } })

    expect(wrapper.findAll('.md-math-block')).toHaveLength(1)
    expect(wrapper.findAll('.md-math-inline')).toHaveLength(4)

    // 表格单元格内含竖线 | 的公式不得错误拆列，始终为 3 列
    const rows = wrapper.findAll('table.md-table tbody tr')
    expect(rows).toHaveLength(2)
    expect(rows[0].findAll('td')).toHaveLength(3)
    expect(rows[1].findAll('td')).toHaveLength(3)
    expect(rows[0].findAll('td')[1].find('.katex').exists()).toBe(true)
    expect(rows[1].findAll('td')[1].find('.katex').exists()).toBe(true)

    // 表格对齐属性通过 DOMPurify 保留
    const headers = wrapper.findAll('table.md-table thead th')
    expect(headers[0].attributes('align')).toBe('left')
    expect(headers[1].attributes('align')).toBe('center')
    expect(headers[2].attributes('align')).toBe('right')
  })

  it('不误伤代码块、行内代码、货币价格、环境变量与普通中括号', () => {
    const sample = `价格从 $100 涨到 $200，合计 $100+$200，变量 $HOME 和 $PATH，引用 [1] [2]。

行内代码 \`$x + y$\`、\`\\(T_i\\)\`、\`\\[W_i\\]\`。

\`\`\`bash
echo $HOME
echo "\\(a + b\\)"
echo "\\[c + d\\]"
\`\`\`
`

    const wrapper = mount(MarkdownStream, { props: { text: sample } })
    expect(wrapper.findAll('.katex')).toHaveLength(0)
    expect(wrapper.text()).toContain('$100')
    expect(wrapper.text()).toContain('$200')
    expect(wrapper.text()).toContain('[1] [2]')
    expect(wrapper.find('pre code').text()).toContain('\\(a + b\\)')
    expect(wrapper.find('pre code').text()).toContain('\\[c + d\\]')
  })

  it('容错支持省略外层反斜杠的独立 LaTeX 命令公式行与顶层 align 环境', () => {
    const sample = `调度指标 [5]：

[ T_i=\\text{完成时刻}-\\text{到达时刻} ]

\\begin{align*}
a &= b + c \\\\
d &= e + f
\\end{align*}`

    const wrapper = mount(MarkdownStream, { props: { text: sample } })
    const blocks = wrapper.findAll('.md-math-block')
    expect(blocks).toHaveLength(2)
    expect(blocks[0].find('.katex').exists()).toBe(true)
    expect(blocks[1].find('.katex').exists()).toBe(true)
  })

  it('支持有序列表与引用块内的块级公式而不打断父结构', () => {
    const sample = `1. 第一项：
   \\[ a^2 + b^2 = c^2 \\]
2. 第二项：
   \\[ E = mc^2 \\]

> 引用推导：
> \\[ \\sqrt{x^2 + y^2} \\]`

    const wrapper = mount(MarkdownStream, { props: { text: sample } })
    const olItems = wrapper.findAll('ol > li')
    expect(olItems).toHaveLength(2)
    expect(olItems[0].find('.md-math-block .katex').exists()).toBe(true)
    expect(olItems[1].find('.md-math-block .katex').exists()).toBe(true)

    const quote = wrapper.find('blockquote')
    expect(quote.exists()).toBe(true)
    expect(quote.find('.md-math-block .katex').exists()).toBe(true)
    // 根号 SVG 经 DOMPurify 后完整保留
    expect(quote.find('svg path').exists()).toBe(true)
  })

  it('流式未闭合公式与非法 LaTeX 宏不抛错，且拦截 XSS 注入', () => {
    // 流式半截公式
    expect(() => renderAssistantMarkdown('正在推导 \\[ W_i = \\frac{T_i}{')).not.toThrow()
    expect(() => renderAssistantMarkdown('行内半截 \\(T_i +')).not.toThrow()
    expect(() => renderAssistantMarkdown('单个美元 $T_i')).not.toThrow()

    // 非法宏优雅降级
    const invalidHtml = renderAssistantMarkdown('结果：$\\notARealMacro{x}$')
    expect(invalidHtml).toContain('katex')

    // XSS 拦截（HTML、Markdown 链接与 KaTeX trust:false）
    const xssWrapper = mount(MarkdownStream, {
      props: {
        text: `<script>alert(1)</script>
<img src=x onerror=alert(2)>

[危险链接](javascript:alert(3))

[安全链接](https://example.com/docs)

$\\href{javascript:alert(4)}{bad}$`,
      },
    })
    expect(xssWrapper.find('script').exists()).toBe(false)
    const img = xssWrapper.find('img')
    if (img.exists()) {
      expect(img.attributes('onerror')).toBeUndefined()
    }
    const anchors = xssWrapper.findAll('a')
    for (const a of anchors) {
      expect(a.attributes('href') ?? '').not.toMatch(/^javascript:/i)
    }
    const safeAnchor = anchors.find((a) => a.text() === '安全链接')
    expect(safeAnchor?.attributes('href')).toBe('https://example.com/docs')
    expect(safeAnchor?.attributes('target')).toBe('_blank')
    expect(safeAnchor?.attributes('rel')).toBe('noopener noreferrer')
    // KaTeX trust:false 不允许生成可点击的 href 链接
    expect(xssWrapper.find('.katex a').exists()).toBe(false)
  })

  it('即使正文碰巧包含占位符前缀也不发生注入碰撞', () => {
    const html = renderAssistantMarkdown('保留原文 EAMATHSLOTI0END 以及公式 $x^2$')
    expect(html).toContain('EAMATHSLOTI0END')
    expect(html).toContain('katex')
  })
})
