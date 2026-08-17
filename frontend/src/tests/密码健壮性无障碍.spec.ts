import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PasswordStrengthMeter from '@/components/auth/PasswordStrengthMeter.vue'

const props = {
  score: 3 as const,
  level: '强' as const,
  feedback: '已达到普通账号要求',
  evaluating: false,
  lengthOk: true,
  characterSetOk: true,
  accountInfoOk: true,
  characterCount: 16,
}

describe('密码健壮性进度条', () => {
  it('提供非颜色提示和完整 ARIA 属性', () => {
    const wrapper = mount(PasswordStrengthMeter, { props })
    const progress = wrapper.get('[role="progressbar"]')
    expect(progress.attributes('aria-valuemin')).toBe('0')
    expect(progress.attributes('aria-valuemax')).toBe('4')
    expect(progress.attributes('aria-valuenow')).toBe('3')
    expect(progress.attributes('aria-valuetext')).toContain('强')
    expect(wrapper.text()).toContain('仅允许字母、数字及特定字符#&_')
    expect(wrapper.findAll('.strength-segment.filled')).toHaveLength(4)
  })

  it('空密码时不渲染', () => {
    const wrapper = mount(PasswordStrengthMeter, { props: { ...props, characterCount: 0 } })
    expect(wrapper.find('.password-strength').exists()).toBe(false)
  })

  it.each([
    [0, '极弱'], [1, '弱'], [2, '一般'], [3, '强'], [4, '很强'],
  ] as const)('展示 %i 分的文字等级', (score, level) => {
    const wrapper = mount(PasswordStrengthMeter, {
      props: { ...props, score, level, lengthOk: score > 0, accountInfoOk: score > 1 },
    })
    expect(wrapper.text()).toContain(level)
    expect(wrapper.classes()).toContain(`score-${score}`)
  })

  it('估算中使用可读等待状态', () => {
    const wrapper = mount(PasswordStrengthMeter, {
      props: { ...props, score: null, level: '', evaluating: true },
    })
    expect(wrapper.text()).toContain('检测中')
    expect(wrapper.get('[role="progressbar"]').attributes('aria-valuetext')).toContain('正在检测')
  })
})
