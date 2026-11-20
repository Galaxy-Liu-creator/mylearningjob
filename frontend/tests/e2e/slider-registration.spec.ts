import { expect, test } from '@playwright/test'
import { mkdir, writeFile } from 'node:fs/promises'
test.use({ channel: 'chrome', video: 'off' })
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

test('邮箱和手机号两个标签，手机号下自动出图，滑块注册与网络重试', async ({ page }) => {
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
  await page.getByLabel('手机号', { exact: true }).fill('13800000000')
  await expect(page.getByRole('slider')).toBeVisible()
  await expect(page.getByRole('button', { name: '点击进行滑块验证' })).toHaveCount(0)
  const phoneBox = (await page.locator('#reg-phone').boundingBox())!
  const pictureBox = (await page.locator('.slider-picture').boundingBox())!
  expect(pictureBox.y).toBeGreaterThan(phoneBox.y + phoneBox.height)
  await page.getByLabel('用户名', { exact: true }).fill('Scholar49')
  await page.getByLabel('密码', { exact: true }).fill('Synthetic_River#Cloud_49&')
  await page.getByLabel('确认密码', { exact: true }).fill('Synthetic_River#Cloud_49&')
  await expect(page.locator('[aria-label="密码健壮性等级"]')).toHaveAttribute('aria-valuenow', /[3-4]/, { timeout: 45_000 })
  await page.locator('.auth-submit').click()
  await expect(page.getByText('请先完成滑块验证', { exact: true })).toBeVisible()
  expect(submissions).toHaveLength(0)
  await expect(page.getByRole('slider')).toBeVisible()
  const range = page.getByRole('slider', { name: '滑块拼图位置' })
  await range.scrollIntoViewIfNeeded()
  const box = (await range.boundingBox())!
  await page.mouse.move(box.x + 5, box.y + box.height / 2)
  await page.mouse.down()
  await page.mouse.move(box.x + box.width * .55, box.y + box.height / 2, { steps: 12 })
  await page.mouse.up()
  await expect(page.getByText('验证通过', { exact: true })).toBeVisible()
  expect(verifiedRequest?.challengeId).toBe(id)
  expect(Number(verifiedRequest?.offset)).toBeGreaterThan(50)
  await page.locator('.auth-submit').click()
  await expect(page.locator('.auth-alert')).toContainText('请重试')
  await page.locator('.auth-submit').click()
  await expect(page).toHaveURL(/\/login\?username=Scholar49/)
  expect(submissions).toHaveLength(2)
  expect(submissions[0]).toEqual(submissions[1])
  expect(submissions[0]?.requestId).toBe(verifiedRequest?.requestId)
  expect(submissions[0]?.phone).toBe('13800000000')
})

test('打开拼图在桌面、矮窗口和缩放下可操作，键盘验证和无障碍通过', async ({ page }) => {
  await page.route('**/api/auth/register/slider/verify', route => route.fulfill({ json: { code: 200, message: 'ok', data: null } }))
  await page.goto('/register')
  await page.getByRole('tab', { name: '手机号注册' }).click()
  await page.getByLabel('手机号', { exact: true }).fill('13800000000')
  await expect(page.getByRole('slider')).toBeVisible()
  for (const [width, height, zoom] of [[1024, 768, 1], [1440, 900, 1], [1920, 1080, 1], [1440, 600, 1], [1440, 900, 1.25]]) {
    await page.setViewportSize({ width: width!, height: height! })
    for (const dark of [false, true]) {
      await page.evaluate(({ dark, zoom }) => {
        document.documentElement.classList.toggle('dark', dark)
        document.documentElement.style.zoom = String(zoom)
      }, { dark, zoom })
      await page.locator('.auth-submit').scrollIntoViewIfNeeded()
      await expect(page.locator('.auth-submit')).toBeInViewport()
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 2)).toBe(true)
      await page.getByRole('slider').scrollIntoViewIfNeeded()
      await expect(page.getByRole('slider')).toBeInViewport()
    }
  }
  await page.addScriptTag({ path: 'node_modules/axe-core/axe.min.js' })
  const violations = await page.evaluate(async () => (await (window as unknown as { axe: { run: (selector: string, options: unknown) => Promise<{ violations: unknown[] }> } })
    .axe.run('.auth-panel', { runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa'] } })).violations)
  expect(violations).toEqual([])
  const slider = page.getByRole('slider')
  await slider.focus(); await slider.press('ArrowRight'); await slider.press('Enter')
  await expect(page.getByText('验证通过', { exact: true })).toBeVisible()
})

test('手机号位于密码下方，滑块按自然流推下按钮且上方字段保持稳定', async ({ page }) => {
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
      await page.getByLabel('手机号', { exact: true }).fill('')
      await expect(page.getByRole('slider')).toHaveCount(0)
      const geometry = () => page.locator('.auth-panel').evaluate(panel => {
        const scale = Number.parseFloat(getComputedStyle(document.documentElement).zoom) || 1
        const bounds = (selector: string) => {
          const element = panel.querySelector(selector) as HTMLElement | null
          if (!element) return null
          const rect = element.getBoundingClientRect()
          return { top: rect.top + panel.scrollTop * scale, bottom: rect.bottom + panel.scrollTop * scale, height: rect.height }
        }
        return { username: bounds('#reg-username')!, password: bounds('.registration-password-group')!,
          phone: bounds('#reg-phone')!, button: bounds('.auth-submit')!, slider: bounds('.phone-slider-verification'),
          gap: parseFloat(getComputedStyle(panel.querySelector('form')!).rowGap),
          justifyContent: getComputedStyle(panel.querySelector('form')!).justifyContent,
          horizontalOverflow: panel.scrollWidth > panel.clientWidth + 2 }
      })
      const before = await geometry()
      expect(before.username.bottom).toBeLessThan(before.password.top)
      expect(before.password.bottom).toBeLessThan(before.phone.top)
      expect(before.justifyContent).not.toBe('space-between')
      expect(before.phone.top - before.password.bottom).toBeLessThan(60 * zoom!)
      await page.getByLabel('手机号', { exact: true }).fill('13800000000')
      await expect(page.getByRole('slider')).toBeVisible()
      const after = await geometry()
      for (const key of ['username', 'password', 'phone'] as const) {
        expect(Math.abs(after[key].top - before[key].top)).toBeLessThan(2)
      }
      expect(after.slider!.top).toBeGreaterThan(after.phone.bottom)
      expect(after.button.top - before.button.top).toBeGreaterThan(after.slider!.height - 2)
      expect(after.horizontalOverflow).toBe(false)
      measurements.push({ width, height, zoom, dark, before, after })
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
