import { describe, expect, it } from 'vitest'
import { GENERAL_SUBJECT_COVER, resolveSubjectVisual } from '@/utils/subjectVisual'

describe('学科受控封面路由', () => {
  it('仅接受服务端生成的公开文件路由', () => {
    expect(resolveSubjectVisual({ name: '新学科', coverUrl: '/api/public/files/42' }).coverUrl)
      .toBe('/api/public/files/42')
  })

  it.each([
    'https://cdn.example.test/cover.png',
    'http://localhost:8080/upload/cover.png',
    '/upload/cover.png',
    '/api/public/files/0',
    '/api/public/files/not-a-number',
  ])('拒绝不受控地址 %s', (coverUrl) => {
    expect(resolveSubjectVisual({ name: '新学科', coverUrl }).coverUrl).toBe(GENERAL_SUBJECT_COVER)
  })
})
