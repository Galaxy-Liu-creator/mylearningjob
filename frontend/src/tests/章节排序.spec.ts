import { describe, expect, it } from 'vitest'
import { compareChapterTitle, extractChapterNumbers, sortByChapterOrder } from '@/utils/chapterSort'

describe('章节自然排序（chapterSort）', () => {
  it('将中文与两位数章节按从小到大排列', () => {
    const titles = [
      '第四章 进程调度',
      '第五章 进程死锁',
      '第十一章 安全机制',
      '第三章 进程同步',
      '第十章 I/O管理',
      '第二章 进程的描述与控制',
      '第一章 操作系统概述',
      '第零章 课程导学',
    ]

    expect([...titles].sort(compareChapterTitle)).toEqual([
      '第零章 课程导学',
      '第一章 操作系统概述',
      '第二章 进程的描述与控制',
      '第三章 进程同步',
      '第四章 进程调度',
      '第五章 进程死锁',
      '第十章 I/O管理',
      '第十一章 安全机制',
    ])
  })

  it('支持嵌套章节、英文标记与前缀标题，且无章节号资源排在后面', () => {
    const items = [
      { id: 1, title: '期末复习总纲', createdAt: '2026-11-20T08:00:00' },
      { id: 2, title: 'Chapter 10 Distributed Systems', createdAt: '2026-11-23T08:00:00' },
      { id: 3, title: '第一章 第二节 系统调用', createdAt: '2026-11-23T08:00:00' },
      { id: 4, title: '2025操作系统 第2章 进程管理', createdAt: '2026-11-23T08:00:00' },
      { id: 5, title: '第一章 第一节 发展历程', createdAt: '2026-11-23T08:00:00' },
      { id: 6, title: '第一章 操作系统概述', createdAt: '2026-11-23T08:00:00' },
    ]

    const sorted = sortByChapterOrder(
      items,
      (item) => item.title,
      (item) => item.createdAt,
      (item) => item.id,
    )

    expect(sorted.map((item) => item.title)).toEqual([
      '第一章 操作系统概述',
      '第一章 第一节 发展历程',
      '第一章 第二节 系统调用',
      '2025操作系统 第2章 进程管理',
      'Chapter 10 Distributed Systems',
      '期末复习总纲',
    ])
  })

  it('不将「二进制原理」「一致性协议」「408考研」误判为章节号', () => {
    expect(extractChapterNumbers('二进制原理入门')).toEqual([])
    expect(extractChapterNumbers('一致性协议详解')).toEqual([])
    expect(extractChapterNumbers('408考研真题汇编')).toEqual([])
    expect(extractChapterNumbers('（一）基础概念')).toEqual([1])
    expect(extractChapterNumbers('1.10 线程模型')).toEqual([1, 10])
  })
})
