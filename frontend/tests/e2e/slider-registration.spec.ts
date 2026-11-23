import { expect, test } from '@playwright/test'
import { mkdir, writeFile } from 'node:fs/promises'

test.use({ video: 'off' })
const id = 'a91c9dc3-efbf-4ec8-b94d-e06d09a903a0'
const png = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aF1sAAAAASUVORK5CYII='

test.beforeEach(async ({ page }) => {
  await page.route('https://fonts.googleapis.com/**', route => route.abort())
  await page.route('https://fonts.gstatic.com/**', route => route.abort())
  await page.route('**/api/auth/register/options', route => route.fulfill({ json: { code: 200, message: 'ok', data: { phoneRegistrationEnabled: false } } }))
  await page.route('**/api/auth/register/slider', route => route.fulfill({ json: { code: 200, message: 'ok', data: {
    challengeId: id, background: png, piece: png, width: 320, height: 144, pieceSize: 48, y: 36, expiresIn: 120,
  } } }))
})

test('邮箱和手机号两个标签，提交时弹窗滑块验证、自动注册与网络重试', async ({ page }) => {
  test.setTimeout(90_000)
  let verifiedRequest: Record<string, unknown> | undefined
  const submissions: Record<string, string>[] = []
  await page.route('**/api/auth/register/slider/verify', async route => {
    verifiedRequest = route.request().postDataJSON()
    await route.fulfill({ json: { code: 200, message: 'ok', data: null } })
  })
  await page.route('**/api/auth/register/account', async route => {
    submissions.push(route.request().postDataJSON())
    await route.fulfill(submissions.length === 1
      ? { status: 503, json: { code: 50301, message: '测试网络中断，请重试', data: null } }
      : { json: { code: 200, message: 'ok', data: null } })
  })
  await page.goto('/register')
  await expect(page.getByRole('tab')).toHaveText(['邮箱注册', '手机号注册'])
  await page.getByRole('tab', { name: '手机号注册' }).click()
  await expect(page.getByRole('slider')).toHaveCount(0)

  // 表单内不提前展示滑块，填写完整校验通过后点击提交再居中弹窗验证
  await page.locator('#reg-username').fill('Scholar49')
  await page.locator('#reg-phone').fill('13800000000')
  await expect(page.getByRole('slider')).toHaveCount(0)
  await page.locator('#reg-password').fill('Synthetic_River#Cloud_49&')
  await page.locator('#reg-confirm').fill('Synthetic_River#Cloud_49&')
  await expect(page.locator('[aria-label="密码健壮性等级"]')).toHaveAttribute('aria-valuenow', /[3-4]/, { timeout: 45_000 })

  await page.locator('.auth-submit').click()
  const dialog = page.getByRole('dialog', { name: '请完成安全验证' })
  await expect(dialog).toBeVisible()
  expect(submissions).toHaveLength(0)

  const range = dialog.getByRole('slider', { name: '滑块拼图位置' })
  await expect(range).toBeVisible()
  const box = (await range.boundingBox())!
  await page.mouse.move(box.x + 5, box.y + box.height / 2)
  await page.mouse.down()
  await page.mouse.move(box.x + box.width * 0.55, box.y + box.height / 2, { steps: 12 })
  await page.mouse.up()

  // 滑块核验通过后自动触发注册；首次模拟 503 失败后保留凭证与请求标识可直接重试
  await expect(page.locator('.auth-alert')).toContainText('请重试')
  expect(verifiedRequest?.challengeId).toBe(id)
  expect(Number(verifiedRequest?.offset)).toBeGreaterThan(50)
  expect(submissions).toHaveLength(1)

  await page.locator('.auth-submit').click()
  await expect(page).toHaveURL(/\/login\?username=Scholar49/)
  expect(submissions).toHaveLength(2)
  expect(submissions[0]).toEqual(submissions[1])
  expect(submissions[0]?.requestId).toBe(verifiedRequest?.requestId)
  expect(submissions[0]?.phone).toBe('13800000000')
})

test('安全验证弹窗在桌面、矮窗口和缩放下可操作，键盘验证和无障碍通过', async ({ page }) => {
  await page.route('**/api/auth/register/slider/verify', route => route.fulfill({ json: { code: 200, message: 'ok', data: null } }))
  await page.route('**/api/auth/register/account', route => route.fulfill({ json: { code: 200, message: 'ok', data: null } }))
  await page.goto('/register')
  await page.getByRole('tab', { name: '手机号注册' }).click()
  await page.locator('#reg-username').fill('Scholar49')
  await page.locator('#reg-phone').fill('13800000000')
  await page.locator('#reg-password').fill('Synthetic_River#Cloud_49&')
  await page.locator('#reg-confirm').fill('Synthetic_River#Cloud_49&')
  await expect(page.locator('[aria-label="密码健壮性等级"]')).toHaveAttribute('aria-valuenow', /[3-4]/, { timeout: 45_000 })
  await page.locator('.auth-submit').click()

  const dialog = page.getByRole('dialog', { name: '请完成安全验证' })
  await expect(dialog).toBeVisible()
  for (const [width, height, zoom] of [[1024, 768, 1], [1440, 900, 1], [1920, 1080, 1], [1440, 600, 1], [1440, 900, 1.25]]) {
    await page.setViewportSize({ width: width!, height: height! })
    for (const dark of [false, true]) {
      await page.evaluate(({ dark, zoom }) => {
        document.documentElement.classList.toggle('dark', dark)
        document.documentElement.style.zoom = String(zoom)
      }, { dark, zoom })
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 2)).toBe(true)
      const slider = dialog.getByRole('slider', { name: '滑块拼图位置' })
      await slider.scrollIntoViewIfNeeded()
      await expect(slider).toBeInViewport()
    }
  }
  await page.addScriptTag({ path: 'node_modules/axe-core/axe.min.js' })
  const violations = await page.evaluate(async () => (await (window as unknown as { axe: { run: (selector: string, options: unknown) => Promise<{ violations: unknown[] }> } })
    .axe.run('.captcha-modal-card', { runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa'] } })).violations)
  expect(violations).toEqual([])
  const slider = dialog.getByRole('slider', { name: '滑块拼图位置' })
  await slider.focus()
  await slider.press('ArrowRight')
  await slider.press('Enter')
  await expect(page).toHaveURL(/\/login\?username=Scholar49/)
})

test('单列垂直流字段顺序稳定，提交前无内嵌滑块且全桌面视口无横向溢出', async ({ page }) => {
  const measurements: unknown[] = []
  await page.goto('/register')
  await page.getByRole('tab', { name: '手机号注册' }).click()
  for (const [width, height, zoom] of [[1104, 797, 1], [1024, 768, 1], [1440, 900, 1], [1920, 1080, 1], [1440, 600, 1], [1440, 900, 1.25]]) {
    await page.setViewportSize({ width: width!, height: height! })
    for (const dark of [false, true]) {
      await page.evaluate(({ dark, zoom }) => {
        document.documentElement.classList.toggle('dark', dark)
        document.documentElement.style.zoom = String(zoom)
      }, { dark, zoom })
      await page.locator('#reg-phone').fill('13800000000')
      await expect(page.getByRole('slider')).toHaveCount(0)
      const geometry = await page.locator('.auth-panel').evaluate(panel => {
        const scale = Number.parseFloat(getComputedStyle(document.documentElement).zoom) || 1
        const bounds = (selector: string) => {
          const element = panel.querySelector(selector) as HTMLElement | null
          if (!element) return null
          const rect = element.getBoundingClientRect()
          return { top: rect.top + panel.scrollTop * scale, bottom: rect.bottom + panel.scrollTop * scale, height: rect.height }
        }
        return {
          username: bounds('#reg-username')!,
          phone: bounds('#reg-phone')!,
          password: bounds('#reg-password')!,
          confirm: bounds('#reg-confirm')!,
          button: bounds('.auth-submit')!,
          justifyContent: getComputedStyle(panel.querySelector('form')!).justifyContent,
          horizontalOverflow: panel.scrollWidth > panel.clientWidth + 2,
        }
      })
      expect(geometry.username.bottom).toBeLessThan(geometry.phone.top)
      expect(geometry.phone.bottom).toBeLessThan(geometry.password.top)
      expect(geometry.password.bottom).toBeLessThan(geometry.confirm.top)
      expect(geometry.confirm.bottom).toBeLessThan(geometry.button.top)
      expect(geometry.justifyContent).not.toBe('space-between')
      expect(geometry.horizontalOverflow).toBe(false)
      measurements.push({ width, height, zoom, dark, geometry })
      if (width === 1104 && zoom === 1) {
        await mkdir('output/playwright/register-flow', { recursive: true })
        await page.screenshot({ path: `output/playwright/register-flow/phone-${dark ? 'dark' : 'light'}-1104.png` })
      }
      await page.locator('.auth-submit').scrollIntoViewIfNeeded()
      await expect(page.locator('.auth-submit')).toBeInViewport()
    }
  }
  await mkdir('output/playwright/register-flow', { recursive: true })
  await writeFile('output/playwright/register-flow/geometry.json', JSON.stringify(measurements, null, 2))
})
