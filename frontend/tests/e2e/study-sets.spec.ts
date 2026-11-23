import { expect, test, type Page } from '@playwright/test'

const subjectId = 2_200_000_001
const keeperTaskA = 2_200_000_101
const keeperTaskB = 2_200_000_102
const keeperNameA = 'W0 Keeper 套题 A'
const keeperNameB = 'W0 Keeper 套题 B'

const studentPassword = requiredEnv('E2E_STUDENT_PASSWORD')
const adminPassword = requiredEnv('E2E_ADMIN_PASSWORD')

test('两套 keeper 可通过稳定 ID 浏览、查看详情并随机练习', async ({ page }) => {
  await login(page, 'student', studentPassword)
  await page.goto(`/subjects/${subjectId}/questions`)

  await expect(page.getByRole('heading', { name: '学科题库' })).toBeVisible()
  const cards = page.locator('.set-card')
  await expect(cards).toHaveCount(2)
  await expect(cards.filter({ hasText: keeperNameA })).toContainText('2 题')
  await expect(cards.filter({ hasText: keeperNameB })).toContainText('2 题')

  const token = await accessToken(page)
  const headers = { Authorization: `Bearer ${token}` }

  const detail = await page.request.get(`/api/question-sets/${keeperTaskA}/questions?mode=view`, { headers })
  expect(detail.status()).toBe(200)
  const detailBody = await detail.json()
  expect(detailBody.code).toBe(200)
  expect(detailBody.data).toHaveLength(2)
  expect(detailBody.data.every((question: { answer?: string }) => Boolean(question.answer))).toBe(true)

  const random = await page.request.get(
    `/api/question-sets/${keeperTaskB}/random?count=1&types=SINGLE`,
    { headers },
  )
  expect(random.status()).toBe(200)
  const randomBody = await random.json()
  expect(randomBody.code).toBe(200)
  expect(randomBody.data).toHaveLength(1)
  expect(randomBody.data[0].answer).toBeNull()

  await cards.filter({ hasText: keeperNameA }).getByRole('button', { name: '查看答案' }).click()
  await expect(page).toHaveURL(/\/practice$/)
  await expect(page.locator('.topbar-mode-tag')).toHaveText('答案查看')
})

test('学习记录和错题按 keeper 分组，其他用户数据保持隔离', async ({ browser }) => {
  const studentContext = await browser.newContext()
  const studentPage = await studentContext.newPage()
  await login(studentPage, 'student', studentPassword)

  await studentPage.goto('/study/records')
  await expect(studentPage.getByRole('heading', { name: '学习记录' })).toBeVisible()
  await expect(studentPage.locator('.history-table tbody tr').filter({ hasText: keeperNameA })).toBeVisible()
  await expect(studentPage.locator('.history-table tbody tr').filter({ hasText: keeperNameB })).toHaveCount(0)

  await studentPage.goto('/study/wrong-book')
  await expect(studentPage.getByRole('heading', { name: '错题本' })).toBeVisible()
  await expect(studentPage.locator('.wrong-group-card').filter({ hasText: keeperNameB })).toBeVisible()
  await studentContext.close()

  const adminContext = await browser.newContext()
  const adminPage = await adminContext.newPage()
  await login(adminPage, 'admin', adminPassword)
  const adminToken = await accessToken(adminPage)
  const headers = { Authorization: `Bearer ${adminToken}` }

  const records = await adminPage.request.get('/api/study/records/sets', { headers })
  expect(records.status()).toBe(200)
  expect((await records.json()).data).toEqual([])

  const wrong = await adminPage.request.get('/api/study/wrong-questions/sets?resolved=0', { headers })
  expect(wrong.status()).toBe(200)
  expect((await wrong.json()).data).toEqual([])
  await adminContext.close()
})

test('匿名用户无法访问套题及学习数据', async ({ page }) => {
  await page.goto(`/subjects/${subjectId}/questions`)
  await expect(page).toHaveURL(/\/login\?redirect=/)

  for (const path of [
    `/api/question-sets/${keeperTaskA}/questions?mode=practice`,
    `/api/question-sets/${keeperTaskA}/random?count=1&types=SINGLE`,
    '/api/study/records/sets',
    '/api/study/wrong-questions/sets?resolved=0',
  ]) {
    const response = await page.request.get(path)
    expect(response.status(), path).toBe(401)
  }
})

async function login(page: Page, username: string, password: string) {
  await page.goto('/login')
  await page.locator('#login-username').fill(username)
  await page.locator('#login-password').fill(password)
  await page.locator('.auth-submit').click()
  await expect(page).not.toHaveURL(/\/login(?:\?|$)/)
}

async function accessToken(page: Page): Promise<string> {
  return page.evaluate(() => {
    const token = localStorage.getItem('ea_access_token') || sessionStorage.getItem('ea_access_token')
    if (!token) throw new Error('Expected authenticated access token in storage')
    return token
  })
}

function requiredEnv(name: string): string {
  const value = process.env[name]
  if (!value) throw new Error(`Missing required Playwright environment variable: ${name}`)
  return value
}
