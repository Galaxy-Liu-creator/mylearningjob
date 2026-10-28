import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError } from 'axios'
import service, { get } from '@/utils/request'
import { ElMessage } from 'element-plus'
import { getStatsOverview, getStatsTrend, getTopWrong } from '@/api/admin'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))
const originalAdapter = service.defaults.adapter
beforeEach(() => {
  service.defaults.adapter = async config => ({ config, status: 200, statusText: 'OK', headers: {}, data: { code: 50000, message: '统计暂不可用', data: null } })
})
afterEach(() => { service.defaults.adapter = originalAdapter; vi.clearAllMocks() })
describe('后台更新由调用页面展示错误', () => {
  it('普通请求仍显示原有错误提示', async () => {
    await expect(get('/api/example')).rejects.toThrow('统计暂不可用')
    expect(ElMessage.error).toHaveBeenCalledOnce()
  })
  it('静默请求继续抛出业务错误，由页面负责呈现', async () => {
    await expect(get('/api/example', undefined, { silent: true })).rejects.toThrow('统计暂不可用')
    expect(ElMessage.error).not.toHaveBeenCalled()
  })
  it('后台网络错误继续抛出，避免浮动提示干扰', async () => {
    service.defaults.adapter = async config => { throw new AxiosError('Network Error', 'ERR_NETWORK', config) }
    await expect(get('/api/example', undefined, { silent: true })).rejects.toThrow('Network Error')
    expect(ElMessage.error).not.toHaveBeenCalled()
    await expect(get('/api/example')).rejects.toThrow('Network Error')
    expect(ElMessage.error).toHaveBeenCalledOnce()
  })
  it('三项统计接口都转发静默配置', async () => {
    const results = await Promise.allSettled([getStatsOverview({ silent: true }), getStatsTrend(30, { silent: true }), getTopWrong(10, { silent: true })])
    expect(results.every(result => result.status === 'rejected')).toBe(true)
    expect(ElMessage.error).not.toHaveBeenCalled()
  })
})
