import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { formatWorkedSolutionMarkdown, renderWorkedSolution } from '@/utils/workedSolution'
import ResourceDetailView from '@/views/resource/ResourceDetailView.vue'
import { getResourceDetail, type ResourceVO } from '@/api/resource'

vi.mock('vue-router', () => ({
  RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' },
  useRoute: () => ({ params: { subjectId: '5', resourceId: '6' }, query: {} }),
  useRouter: () => ({ push: vi.fn() }),
}))

vi.mock('@/api/resource', () => ({
  getResourceDetail: vi.fn(),
  updateResource: vi.fn(),
  downloadResourceSource: vi.fn(),
  recordResourceRead: vi.fn().mockResolvedValue(null),
  recordResourceReadKeepalive: vi.fn(),
}))

describe('例题解析分步排版', () => {
  it('将最低松弛度优先（LLF）按时间节点拆成独立步骤并保留续行与结尾说明', () => {
    const raw = [
      '0时刻：任务A的截止时间T=20，当前Tc=0，剩余执行时间Ts=10，松弛度L_A=20-0-10=10；任务B的截止时间T=50，Tc=0，Ts=25，松弛度L_B=50-0-25=25。L_A < L_B，故调度A执行。',
      'A执行10ms后完成（10时刻），A的下一个实例在20时刻就绪。',
      '10时刻：只有B就绪，B开始执行。B已执行10ms，还需15ms。',
      '20时刻：A的第二个实例就绪（截止时间40，剩余执行10ms，松弛度L_A = 40-20-10=10）；B的剩余执行时间为15ms，截止时间50，松弛度L_B = 50-20-15=15。L_A < L_B，A抢占B，A执行。',
      'A执行10ms后完成（30时刻）。A的下一个实例在40时刻就绪。',
      '30时刻：B重新开始执行，还需15ms。B在45时刻完成（30+15）。',
      '40时刻：A的第三个实例就绪（截止时间60，剩余10ms），但B尚未完成，A等待。',
      '45时刻：B完成。A开始执行，55时刻完成。',
      '... 以此类推。',
    ].join('\n')

    const html = renderWorkedSolution(raw)
    const div = document.createElement('div')
    div.innerHTML = html

    const items = Array.from(div.querySelectorAll('ul > li'))
    expect(items).toHaveLength(6)
    expect(items[0].querySelector('strong')?.textContent).toBe('0时刻')
    expect(items[0].textContent).toContain('A执行10ms后完成（10时刻）')
    expect(items[1].querySelector('strong')?.textContent).toBe('10时刻')
    expect(items[2].querySelector('strong')?.textContent).toBe('20时刻')
    expect(items[2].textContent).toContain('A执行10ms后完成（30时刻）')
    expect(items[3].querySelector('strong')?.textContent).toBe('30时刻')
    expect(items[4].querySelector('strong')?.textContent).toBe('40时刻')
    expect(items[5].querySelector('strong')?.textContent).toBe('45时刻')

    // 结尾「... 以此类推。」独立成段，不被吞进第 6 步
    const paragraphs = Array.from(div.querySelectorAll(':scope > p'))
    expect(paragraphs.some((p) => p.textContent?.includes('以此类推'))).toBe(true)
    expect(div.querySelector('table')).toBeNull()
  })

  it('拆分单行内联多步骤（顺序执行/交叉执行）、多阶段分组小标题与银行家算法 5 步列表', () => {
    // 1. 单行无换行：顺序执行 + 交叉执行 + 最终结论
    const inlineRaw =
      '顺序执行：P1执行后counter=1，P2执行后counter=2。交叉执行：P1读取counter=0到register1，register1=1；P2读取counter=0到register2，register2=1。最终counter=1。'
    const inlineDiv = document.createElement('div')
    inlineDiv.innerHTML = renderWorkedSolution(inlineRaw)
    expect(inlineDiv.querySelectorAll('ul > li')).toHaveLength(2)
    expect(inlineDiv.querySelectorAll(':scope > p').length).toBeGreaterThanOrEqual(1)

    // 2. 分组小标题（调度过程： / 计算周转时间：）
    const groupedRaw = [
      '调度过程：',
      '0时刻作业1到达，开始运行，10时刻完成。',
      '10时刻，就绪队列中有作业2和作业3，选择作业2运行。',
      '计算周转时间：',
      '作业1：完成10，周转时间=10。',
      '作业2：完成40，周转时间=37。',
      '平均周转时间=23.5s。',
    ].join('\n')
    const groupedDiv = document.createElement('div')
    groupedDiv.innerHTML = renderWorkedSolution(groupedRaw)
    expect(Array.from(groupedDiv.querySelectorAll('h4')).map((h) => h.textContent)).toEqual([
      '调度过程',
      '计算周转时间',
    ])
    expect(groupedDiv.querySelectorAll('ul > li')).toHaveLength(4)

    // 3. 银行家算法 5 步有序列表：保留为 <ol> 绝不转为枚举表格，且结论独立成段
    const bankerRaw = [
      '当前Available=(3,3,2)。',
      '1. Need1=(1,2,2) ≤ Work，P1可完成。',
      '2. Need3=(0,1,1) ≤ Work，P3可完成。',
      '3. Need4=(4,3,1) ≤ Work，P4可完成。',
      '4. Need2=(6,0,0) ≤ Work，P2可完成。',
      '5. Need0=(7,4,3) ≤ Work，P0可完成。',
      '所有进程均可完成，系统安全。',
    ].join('\n')
    const bankerDiv = document.createElement('div')
    bankerDiv.innerHTML = renderWorkedSolution(bankerRaw)
    expect(bankerDiv.querySelectorAll('ol > li')).toHaveLength(5)
    expect(bankerDiv.querySelector('.reader-enum-table')).toBeNull()
    expect(Array.from(bankerDiv.querySelectorAll(':scope > p')).map((p) => p.textContent?.trim())).toEqual([
      '当前Available=(3,3,2)。',
      '所有进程均可完成，系统安全。',
    ])
  })

  it('保留代码块与表格原文并严格防 XSS，且在阅读台展开后按分步 DOM 渲染', async () => {
    const mdWithCodeAndXss = [
      '0时刻：分析任务 <script>alert(1)</script><img src=x onerror=alert(2)>',
      '10时刻：执行代码',
      '```c',
      '// 0时刻：代码注释不应被改写',
      'int x = 1;',
      '```',
    ].join('\n')

    const formatted = formatWorkedSolutionMarkdown(mdWithCodeAndXss)
    expect(formatted).toContain('// 0时刻：代码注释不应被改写')

    const resource: ResourceVO = {
      id: 6,
      subjectId: 5,
      title: '第四章 进程调度',
      canEdit: false,
      canDownloadSource: false,
      status: 'PUBLISHED',
      blocks: [
        {
          id: 97,
          resourceId: 6,
          sort: 1,
          title: '实时系统中的调度',
          keyPoints: ['最低松弛度优先（LLF）按松弛度最小调度'],
          examples: [],
          workedExamples: [
            {
              title: '最低松弛度优先（LLF）调度示例',
              prompt: '分析两个周期性实时任务 A 和 B 的调度过程。',
              solution: mdWithCodeAndXss,
              answer: '第一行结论\n第二行结论',
            },
          ],
        },
      ],
      createdAt: '2026-11-25T10:00:00',
      updatedAt: '2026-11-25T10:00:00',
    }
    vi.mocked(getResourceDetail).mockResolvedValue(resource)

    const wrapper = mount(ResourceDetailView, {
      global: { plugins: [ElementPlus], stubs: { teleport: true } },
    })
    await flushPromises()

    await wrapper.get('.reader-worked-toggle').trigger('click')
    const solution = wrapper.get('.reader-worked-steps')
    expect(solution.findAll('ul > li')).toHaveLength(2)
    expect(solution.find('pre code').text()).toContain('// 0时刻：代码注释不应被改写')
    expect(solution.find('script').exists()).toBe(false)
    expect(solution.find('img').exists()).toBe(false)
    expect(wrapper.get('.reader-worked-answer-text').text()).toContain('第一行结论')
    wrapper.unmount()
  })
})
