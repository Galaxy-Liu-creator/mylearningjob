import { describe, expect, it } from 'vitest'
import { buildBlockContentFlow, splitMarkdownUnits } from '@/utils/readerContentFlow'
import type { ResourceBlockImageVO } from '@/api/resource'

const img = (id: number, caption: string, pageNo?: number, assetKey?: string): ResourceBlockImageVO => ({
  storedFileId: id,
  url: `/api/files/${id}/download?inline=true`,
  caption,
  pageNo,
  assetKey,
})

describe('讲义正文对应位置插图混排（readerContentFlow）', () => {
  it('按正文内显式 [[图:IMG_k]] 标记精准插图并清除失效占位符', () => {
    const md = [
      '### 第一节 进程定义',
      '',
      '进程是程序的一次执行过程。',
      '',
      '[[图:IMG_1]]',
      '',
      '### 第二节 进程状态',
      '',
      '进程可在就绪、运行、阻塞三态之间转换。',
      '',
      '[[图:IMG_99]]',
      '',
      '[[FIG:IMG_2]]',
      '',
      '### 第三节 总结',
      '',
      '以上完成了状态转换说明。',
    ].join('\n')

    const flow = buildBlockContentFlow(
      md,
      [
        img(101, '进程实体组成图', 5, 'IMG_1'),
        img(102, '进程五态转换图', 8, 'IMG_2'),
      ],
      '5-10',
    )

    expect(flow.map((s) => s.type)).toEqual(['markdown', 'figures', 'markdown', 'figures', 'markdown'])
    expect(flow[0]!.type === 'markdown' && flow[0]!.html).toContain('第一节 进程定义')
    expect(flow[1]!.type === 'figures' && flow[1]!.images.map((i) => i.storedFileId)).toEqual([101])
    expect(flow[2]!.type === 'markdown' && flow[2]!.html).toContain('第二节 进程状态')
    expect(flow[2]!.type === 'markdown' && flow[2]!.html).not.toContain('IMG_99')
    expect(flow[3]!.type === 'figures' && flow[3]!.images.map((i) => i.storedFileId)).toEqual([102])
    expect(flow[4]!.type === 'markdown' && flow[4]!.html).toContain('第三节 总结')
  })

  it('对存量无显式标记的讲义按图注语义与页码就地插入对应段落下方，不统一堆在末尾', () => {
    const md = [
      '## 操作系统在计算机系统中的位置',
      '操作系统位于硬件层之上、系统层和应用层之间，如下图所示：',
      '',
      '| 层次 | 组件 |',
      '| --- | --- |',
      '| 应用层 | 应用程序 |',
      '| 硬件层 | CPU、内存 |',
      '',
      '## 操作系统的功能',
      '提供硬件接口与软件接口，屏蔽底层硬件细节。',
      '',
      '## 操作系统的定义',
      '操作系统作为资源管理者，管理和控制计算机系统中的硬件和软件资源。',
    ].join('\n')

    const flow = buildBlockContentFlow(
      md,
      [
        img(11, '操作系统在计算机系统中的位置示意图', 10, 'IMG_3'),
        img(14, '操作系统作为资源管理者的示意图', 18, 'IMG_6'),
      ],
      '10-13, 18, 22',
    )

    // 第一张图应插在「操作系统在计算机系统中的位置」相关段落后、且早于「操作系统的功能」；第二张图在「操作系统的定义」之后
    expect(flow.map((s) => s.type)).toEqual(['markdown', 'figures', 'markdown', 'figures'])
    expect(flow[0]!.type === 'markdown' && flow[0]!.html).toContain('操作系统在计算机系统中的位置')
    expect(flow[0]!.type === 'markdown' && flow[0]!.html).not.toContain('操作系统的功能')
    expect(flow[1]!.type === 'figures' && flow[1]!.images.map((i) => i.storedFileId)).toEqual([11])
    expect(flow[2]!.type === 'markdown' && flow[2]!.html).toContain('操作系统的功能')
    expect(flow[2]!.type === 'markdown' && flow[2]!.html).toContain('操作系统的定义')
    expect(flow[3]!.type === 'figures' && flow[3]!.images.map((i) => i.storedFileId)).toEqual([14])
  })

  it('例题多图场景将先来先服务表格图与短进程优先图示分别归位到对应例题下方', () => {
    const md = [
      '### 算法优点',
      '短进程优先可有效降低平均等待时间。',
      '',
      '### 例题：四个作业的先来先服务调度执行过程',
      '',
      '| 作业号 | 到达时刻 |',
      '| --- | --- |',
      '| 1 | 0 |',
      '',
      '### 例题：四个作业的短进程优先调度执行过程',
      '',
      '| 作业号 | 估计运行时间 |',
      '| --- | --- |',
      '| 1 | 10 |',
    ].join('\n')

    const flow = buildBlockContentFlow(
      md,
      [
        img(63, '表4-1 四个作业先来先服务调度执行过程', 19, 'IMG_1'),
        img(64, '短进程优先调度执行过程计算示例', 21, 'IMG_2'),
        img(65, '短进程优先调度执行过程表格', 22, 'IMG_3'),
      ],
      '15-23',
    )

    expect(flow.map((s) => s.type)).toEqual(['markdown', 'figures', 'markdown', 'figures'])
    expect(flow[0]!.type === 'markdown' && flow[0]!.html).toContain('先来先服务调度执行过程')
    expect(flow[0]!.type === 'markdown' && flow[0]!.html).not.toContain('短进程优先调度执行过程')
    expect(flow[1]!.type === 'figures' && flow[1]!.images.map((i) => i.storedFileId)).toEqual([63])
    expect(flow[2]!.type === 'markdown' && flow[2]!.html).toContain('短进程优先调度执行过程')
    expect(flow[3]!.type === 'figures' && flow[3]!.images.map((i) => i.storedFileId)).toEqual([64, 65])
  })

  it('拆块时不截断围栏代码块与 Markdown 表格', () => {
    const md = [
      '### 伪代码',
      '```c',
      'while (lock) {',
      '  // 忙等',
      '}',
      '```',
      '',
      '| 列A | 列B |',
      '| --- | --- |',
      '| 1 | 2 |',
    ].join('\n')

    const units = splitMarkdownUnits(md)
    expect(units).toHaveLength(3)
    expect(units[0]!.kind).toBe('heading')
    expect(units[1]!.raw).toContain('while (lock)')
    expect(units[1]!.raw).toContain('```')
    expect(units[2]!.raw).toContain('| 1 | 2 |')
  })
})
