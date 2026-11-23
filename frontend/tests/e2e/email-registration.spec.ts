import { expect, test } from '@playwright/test'
import { mkdir, writeFile } from 'node:fs/promises'

test.use({ video: 'off' })
test.beforeEach(async ({ page }) => {
  await page.route('https://fonts.googleapis.com/**', route => route.abort())
  await page.route('https://fonts.gstatic.com/**', route => route.abort())
  await page.route('**/api/auth/register/options', route => route.fulfill({ json: { code: 200, message: 'ok', data: { phoneRegistrationEnabled: true } } }))
})

test('邮箱注册保留失败现场和请求标识，成功后预填登录用户名', async ({ page }) => {
  const submissions: Record<string, string>[] = []
  await page.route('**/api/auth/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    if (path === '/api/auth/register/options') {
      await route.fulfill({ json: { code: 200, message: 'ok', data: { phoneRegistrationEnabled: true } } })
    } else if (path === '/api/auth/register/email-code') {
      expect(route.request().postDataJSON()).toEqual({ email: 'student@example.test' })
      await route.fulfill({ json: { code: 200, message: 'ok', data: { expiresIn: 300, retryAfter: 60 } } })
    } else if (path === '/api/auth/register') {
      submissions.push(route.request().postDataJSON())
      await route.fulfill(submissions.length === 1
        ? { status: 503, json: { code: 50301, message: '测试服务暂时不可用，请重试', data: null } }
        : { json: { code: 200, message: 'ok', data: null } })
    } else await route.fulfill({ json: { code: 200, message: 'ok', data: [] } })
  })
  await page.goto('/register')
  await page.getByRole('tab', { name: '邮箱注册', exact: true }).click()
  await page.locator('#reg-username').fill('Scholar49')
  await page.locator('#reg-email').fill('Student@Example.test')
  await page.getByRole('button', { name: '发送验证码', exact: true }).click()
  await expect(page.locator('#reg-code-status')).toContainText('验证码已发送')
  await expect(page.locator('.verification-send')).toBeDisabled()
  await page.locator('#reg-code').fill('083529')
  await page.locator('#reg-password').fill('Synthetic_River#Cloud_49&')
  await page.locator('#reg-confirm').fill('Synthetic_River#Cloud_49&')
  await expect(page.locator('[aria-label="密码健壮性检查"]')).toBeVisible()
  await expect(page.locator('[aria-label="密码健壮性等级"]')).toHaveAttribute('aria-valuenow', /[3-4]/, { timeout: 20_000 })
  await expect(page.locator('.auth-submit')).toBeEnabled()
  await page.locator('.auth-submit').click()
  await expect(page.locator('.auth-alert')).toContainText('请重试')
  await expect(page.locator('#reg-code')).toHaveValue('083529')
  await expect(page.locator('#reg-password')).toHaveValue('Synthetic_River#Cloud_49&')
  await page.locator('.auth-submit').click()
  await expect(page).toHaveURL(/\/login\?username=/)
  expect(submissions).toHaveLength(2)
  expect(submissions[0]!.requestId).toBe(submissions[1]!.requestId)
  await expect(page.locator('#login-username')).toHaveValue('Scholar49')
})

test('注册书签支持键盘，切换保留账户字段并隔离验证码', async ({ page }) => {
  await page.goto('/register')
  await page.getByRole('tab', { name: '邮箱注册', exact: true }).click()
  await page.locator('#reg-username').fill('Scholar49')
  await page.locator('#reg-email').fill('student@example.test')
  await page.locator('#reg-code').fill('083529')
  await page.getByRole('tab', { name: '邮箱注册' }).focus()
  await page.keyboard.press('ArrowRight')
  await expect(page.getByRole('tab', { name: '手机号注册' })).toBeFocused()
  await expect(page.getByRole('tab', { name: '手机号注册' })).toHaveAttribute('aria-selected', 'true')
  await expect(page.locator('#reg-username')).toHaveValue('Scholar49')
  await expect(page.locator('#reg-sms-code')).toBeEnabled()
  await expect(page.locator('.auth-submit')).toBeEnabled()
  await page.keyboard.press('ArrowLeft')
  await expect(page.locator('#reg-email')).toHaveValue('student@example.test')
  await expect(page.locator('#reg-code')).toHaveValue('')
})

test('注册在桌面、矮窗口、缩放和主题下布局稳定且操作可达', async ({ page }) => {
  test.setTimeout(90_000)
  const measurements: unknown[] = []
  await page.goto('/register')
  await page.getByRole('tab', { name: '邮箱注册', exact: true }).click()
  for (const [width, height, zoom] of [[1024, 768, 1], [1440, 900, 1], [1920, 1080, 1], [1440, 600, 1], [1440, 900, 1.25], [1152, 720, 1]]) {
    await page.setViewportSize({ width: width!, height: height! })
    for (const dark of [false, true]) {
      await page.getByRole('tab', { name: '邮箱注册', exact: true }).click()
      await page.evaluate(({ dark, zoom }) => {
        document.documentElement.classList.toggle('dark', dark)
        document.documentElement.style.zoom = String(zoom)
      }, { dark, zoom })
      await page.locator('#reg-password').fill('Synthetic_River#Cloud_49&')
      await expect(page.locator('[aria-label="密码健壮性等级"]')).toHaveAttribute('aria-valuenow', /[0-4]/, { timeout: 20_000 })
      for (const method of ['邮箱注册', '手机号注册']) {
        await page.getByRole('tab', { name: method, exact: true }).click()
        await page.locator('.auth-submit').scrollIntoViewIfNeeded()
        await expect(page.locator('.auth-submit')).toBeInViewport()
        await page.locator('.auth-foot-row').scrollIntoViewIfNeeded()
        await expect(page.locator('.auth-foot-row')).toBeInViewport()
        const geometry = await page.locator('.auth-panel').evaluate((panel) => {
          const columns = getComputedStyle(document.querySelector('.auth-shell-body')!).gridTemplateColumns.split(' ').map(Number.parseFloat)
          return {
            columns,
            documentHeight: document.documentElement.scrollHeight,
            viewportHeight: innerHeight,
            documentWidth: document.documentElement.scrollWidth,
            viewportWidth: innerWidth,
            panelOverflowX: panel.scrollWidth > panel.clientWidth + 2,
          }
        })
        measurements.push({ width, height, zoom, dark, method, ...geometry })
        expect(Math.abs(geometry.columns[0]! - geometry.columns[1]!)).toBeLessThan(2)
        expect(geometry.documentWidth).toBeLessThanOrEqual(geometry.viewportWidth + 2)
        expect(geometry.panelOverflowX).toBe(false)
      }
    }
  }
  await mkdir('/tmp/learning-registration-tabs', { recursive: true })
  await writeFile('/tmp/learning-registration-tabs/geometry.json', JSON.stringify(measurements, null, 2))
  await test.info().attach('registration-geometry.json', { body: JSON.stringify(measurements, null, 2), contentType: 'application/json' })
})

test('登录保持三种标识入口，注册错误和两种书签可访问', async ({ page }) => {
  for (const [width, height] of [[1024, 768], [1440, 900], [1920, 1080], [1440, 600]]) {
    await page.setViewportSize({ width: width!, height: height! })
    await page.goto('/login?username=Scholar49')
    await expect(page.locator('#login-username')).toHaveValue('Scholar49')
    await page.locator('.auth-submit').scrollIntoViewIfNeeded()
    await expect(page.locator('.auth-submit')).toBeInViewport()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 2)).toBe(true)
  }
  await page.goto('/register')
  await page.getByRole('tab', { name: '邮箱注册', exact: true }).click()
  await page.locator('.auth-submit').click()
  await expect(page.getByText('请输入用户名', { exact: true })).toBeVisible()
  await expect(page.getByText('请输入邮箱', { exact: true })).toBeVisible()
  await page.locator('.auth-foot-row').scrollIntoViewIfNeeded()
  await expect(page.locator('.auth-foot-row')).toBeInViewport()
  await page.addScriptTag({ path: 'node_modules/axe-core/axe.min.js' })
  for (const name of ['邮箱注册', '手机号注册']) {
    await page.getByRole('tab', { name, exact: true }).click()
    const issues = await page.evaluate(async () => {
      const result = await (window as unknown as { axe: { run: (selector: string, options: unknown) => Promise<{ violations: unknown[] }> } }).axe.run('.auth-panel', { runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa'] } })
      return result.violations
    })
    expect(issues).toEqual([])
  }
})

test('手机号注册发码、失败重试及登录预填', async ({ page }) => {
  const submissions: Record<string, string>[] = []
  await page.route('**/api/auth/**', async route => {
    const path = new URL(route.request().url()).pathname
    if (path === '/api/auth/register/options') {
      await route.fulfill({ json: { code: 200, message: 'ok', data: { phoneRegistrationEnabled: true } } })
    } else if (path === '/api/auth/register/phone-code') {
      expect(route.request().postDataJSON()).toEqual({ phone: '13800000000' })
      await route.fulfill({ json: { code: 200, message: 'ok', data: { verificationId: 'a91c9dc3-efbf-4ec8-b94d-e06d09a903a0', expiresIn: 300, retryAfter: 60 } } })
    } else if (path === '/api/auth/register/phone') {
      submissions.push(route.request().postDataJSON())
      await route.fulfill(submissions.length === 1
        ? { status: 503, json: { code: 50302, message: '短信认证服务暂时不可用，请稍后重试', data: null } }
        : { json: { code: 200, message: 'ok', data: null } })
    } else await route.fulfill({ json: { code: 200, message: 'ok', data: [] } })
  })
  await page.goto('/register')
  await page.getByRole('tab', { name: '邮箱注册', exact: true }).click()
  await page.getByRole('tab', { name: '手机号注册' }).click()
  await page.locator('#reg-username').fill('Scholar49')
  await page.locator('#reg-phone').fill('13800000000')
  await page.getByRole('button', { name: '发送验证码', exact: true }).click()
  await expect(page.locator('#reg-code-status')).toContainText('验证码已发送')
  await page.locator('#reg-sms-code').fill('123456')
  await page.locator('#reg-password').fill('Synthetic_River#Cloud_49&')
  await page.locator('#reg-confirm').fill('Synthetic_River#Cloud_49&')
  await expect(page.locator('[aria-label="密码健壮性等级"]')).toHaveAttribute('aria-valuenow', /[3-4]/, { timeout: 20_000 })
  await page.locator('.auth-submit').click()
  await expect(page.locator('.auth-alert')).toContainText('稍后重试')
  await expect(page.locator('#reg-sms-code')).toHaveValue('123456')
  await page.locator('.auth-submit').click()
  await expect(page).toHaveURL(/\/login\?username=/)
  expect(submissions).toHaveLength(2)
  expect(submissions[0]!.verificationId).toBe('a91c9dc3-efbf-4ec8-b94d-e06d09a903a0')
  expect(submissions[0]!.requestId).toBe(submissions[1]!.requestId)
  await expect(page.locator('#login-username')).toHaveValue('Scholar49')
})
