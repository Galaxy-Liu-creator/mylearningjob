import { describe, expect, it } from 'vitest'
import { downloadCsv, sanitizeCsvCell, serializeCsv } from '@/utils/csv'
import { vi } from 'vitest'

describe('CSV 公式注入防护', () => {
  it.each(['=1+1', '+cmd', '-2+3', '@SUM(A1)', '\t=1', '\r=1', '\n=1'])(
    '为危险值添加单引号: %s',
    (value) => expect(sanitizeCsvCell(value)).toBe(`'${value}`),
  )

  it('保留正常中文并按 RFC4180 转义', () => {
    expect(serializeCsv(['中文', '包含,逗号'], [['包含"引号', '换\n行']])).toBe(
      '"中文","包含,逗号"\r\n"包含""引号","换\n行"',
    )
  })

  it('通过一次性对象 URL 下载并及时释放', () => {
    const create = vi.fn(() => 'blob:test')
    const revoke = vi.fn()
    Object.defineProperty(URL, 'createObjectURL', { value: create, configurable: true })
    Object.defineProperty(URL, 'revokeObjectURL', { value: revoke, configurable: true })
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined)
    downloadCsv('安全.csv', ['列'], [['正常']])
    expect(create).toHaveBeenCalledOnce()
    expect(click).toHaveBeenCalledOnce()
    expect(revoke).toHaveBeenCalledWith('blob:test')
  })
})
