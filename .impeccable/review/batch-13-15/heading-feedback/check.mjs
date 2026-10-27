import { createRequire } from 'node:module'
import fs from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
const root = fileURLToPath(new URL('../../../../', import.meta.url)).replace(/\/$/, '')
const require = createRequire(root + '/frontend/package.json')
const { chromium } = require('playwright')
const out = root + '/.impeccable/review/batch-13-15/heading-feedback'
await fs.mkdir(out, { recursive: true })
const browser = await chromium.launch({ executablePath: '/usr/bin/google-chrome', headless: true, args: ['--no-sandbox'] })
const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' })
await context.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//, route => route.fulfill({ status: 200, contentType: 'text/css', body: '' }))
const page = await context.newPage()
page.setDefaultTimeout(10000)
const checks = [], a11y = [], errors = []
page.on('pageerror', error => errors.push(error.message))
function check(name, pass, detail) { checks.push({ name, pass: !!pass, ...(detail === undefined ? {} : { detail }) }); if (!pass) console.log('FAIL', name, JSON.stringify(detail)) }
async function open(screen) {
  await page.goto('http://127.0.0.1:5180/__ui-preview?screen=' + screen)
  await page.waitForSelector(screen === 'preference' ? '[data-testid="preference-page"]' : `[data-mode="${screen === 'answers' ? 'answer-review' : 'practice'}"]`)
  await page.evaluate(() => document.fonts.ready)
}
async function axe(name) {
  await page.addScriptTag({ path: require.resolve('axe-core/axe.min.js') })
  const violations = await page.evaluate(async () => (await axe.run(document, { runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21aa'] } })).violations.map(item => ({ id: item.id, impact: item.impact, nodes: item.nodes.map(node => ({ target: node.target, summary: node.failureSummary })) })))
  a11y.push({ name, violations }); check(name + ' accessibility', !violations.length, violations)
}
try {
  for (const screen of ['preference', 'practice', 'answers']) {
    await open(screen)
    for (const [name, width, height] of [['1024', 1024, 768], ['1440', 1440, 900], ['1920', 1920, 1080], ['short', 1024, 600], ['zoom200', 720, 450]]) {
      await page.setViewportSize({ width, height })
      await page.evaluate(() => window.scrollTo(0, 0))
      const bounds = await page.evaluate(() => ({ scrollWidth: document.documentElement.scrollWidth, overflow: [...document.querySelectorAll('button,input,textarea,select,a')].filter(element => { const rect = element.getBoundingClientRect(); return rect.width > 0 && rect.height > 0 && (rect.right > innerWidth + 2 || rect.left < -2) }).map(element => ({ tag: element.tagName, text: (element.textContent || element.getAttribute('aria-label') || '').trim().slice(0, 40) })) }))
      check(screen + ' layout ' + name, bounds.scrollWidth <= width + 1 && !bounds.overflow.length, bounds)
      await page.screenshot({ path: `${out}/${screen}-${name}.png`, fullPage: true })
      if (screen === 'preference' && name === 'zoom200') {
        for (const [suffix, selector] of [['top', '#theme-heading'], ['controls', '#practice-heading'], ['export', '#export-heading']]) {
          await page.locator(selector).scrollIntoViewIfNeeded()
          await page.screenshot({ path: `${out}/preference-zoom200-${suffix}.png` })
        }
      }
    }
    await page.setViewportSize({ width: 1440, height: 900 });
    check(screen + ' has no visible main page heading', await page.locator('main h1').evaluateAll(elements => elements.length === 1 && elements.every(element => { const rect = element.getBoundingClientRect(); return rect.width <= 1 && rect.height <= 1 })));
    check(screen + ' has no redundant back control', await page.getByRole('button', { name: /^(返回|返回题库)$/ }).count() === 0);
    await axe(screen + ' light')
    await page.getByRole('button', { name: '切换到夜间模式' }).click()
    await page.screenshot({ path: `${out}/${screen}-dark.png`, fullPage: true }); await axe(screen + ' dark')
  }
  await open('preference')
  check('settings contain no helper slogans or repeated page heading', await page.locator('.pref-hint,.local-save-note').count() === 0 && await page.getByRole('heading', { name: '偏好设置', exact: true }).evaluate(element => { const rect = element.getBoundingClientRect(); return rect.width <= 1 && rect.height <= 1 }))
  check('reading preview contains subject content only', !await page.getByText('从理解到练习', { exact: true }).count())
  await page.getByRole('radio', { name: '大', exact: true }).check()
  await page.getByRole('radio', { name: '30 题', exact: true }).first().check()
  await page.getByRole('switch', { name: '答对自动跳题' }).click()
  await page.reload()
  check('preference changes persist', await page.evaluate(() => localStorage.getItem('ea_font_scale') === 'l' && localStorage.getItem('ea_practice_count') === '30' && localStorage.getItem('ea_auto_advance') === '1'))
  for (const id of ['export-wrong', 'export-records']) {
    const [download] = await Promise.all([page.waitForEvent('download'), page.getByTestId(id).click()])
    const data = await fs.readFile(await download.path(), 'utf8')
    check(id + ' includes 101 rows across two pages', data.split(/\r?\n/).filter(Boolean).length === 102)
  }
  await open('practice')
  await page.locator('.option-item').first().click()
  await page.reload()
  check('draft restores after reload', await page.locator('.option-item').first().getAttribute('aria-checked') === 'true')
  await page.route('**/api/questions/*/submit', route => route.fulfill({ status: 503, contentType: 'application/json', body: JSON.stringify({ code: 50300, message: '预览保存失败' }) }))
  await page.getByRole('button', { name: '保存答案', exact: true }).click()
  await page.getByRole('alert').filter({ hasText: '答案保存失败' }).waitFor()
  check('save failure retains answer', await page.locator('.option-item').first().getAttribute('aria-checked') === 'true')
  await page.unroute('**/api/questions/*/submit')
  await page.getByRole('button', { name: '保存答案', exact: true }).click()
  await page.locator('.verdict.is-correct').waitFor(); check('single answer retries successfully', true)
  await page.getByRole('button', { name: '下一题' }).click()
  await page.locator('.option-item').nth(0).click(); await page.locator('.option-item').nth(2).click()
  await page.getByRole('button', { name: '保存答案', exact: true }).click()
  await page.locator('.verdict.is-correct').waitFor(); check('multiple selection saves', true)
  await page.getByRole('button', { name: '下一题' }).click()
  await page.getByRole('button', { name: '正确', exact: true }).click()
  await page.getByRole('button', { name: '保存答案', exact: true }).click()
  await page.locator('.verdict.is-correct').waitFor(); check('judgment saves', true)
  await page.getByRole('button', { name: '下一题' }).click()
  check('essay no draft helper text', await page.locator('.essay-hint').count() === 0)
  await page.getByRole('textbox', { name: '作答区' }).fill('对称加密使用相同密钥，如 AES；非对称加密使用公私钥，如 RSA。')
  await page.getByRole('button', { name: '保存答案', exact: true }).click()
  await page.getByRole('button', { name: '我答对了' }).click()
  await page.getByText('已记录自评结果：答对', { exact: true }).waitFor(); check('essay self grade saves', true)
  await page.getByRole('button', { name: 'AI 答案解析', exact: true }).click()
  await page.locator('.ai-drawer-body').getByText('比较时可从密钥关系、性能以及典型用途展开。', { exact: false }).waitFor()
  await page.screenshot({ path: `${out}/practice-essay-ai.png`, fullPage: true }); check('AI preview stream completes', true)
  await open('answers')
  check('answer review removes secondary mode label', await page.locator('.answer-review-status').count() === 0)
  check('answer review keeps read only controls', !await page.getByRole('button', { name: '保存答案', exact: true }).count() && !await page.getByTestId('finish-practice').count())
  await page.locator('[data-question-index="3"]').click()
  check('answer review shows essay reference', await page.getByRole('heading', { name: '参考答案', exact: true }).isVisible() && !await page.getByRole('textbox', { name: '作答区' }).count())
  await page.getByRole('button', { name: '开始本套练习', exact: true }).click()
  await page.waitForSelector('[data-mode="practice"]')
  check('review starts fresh practice', await page.locator('.option-item').first().getAttribute('aria-checked') === 'false')
  check('no uncaught browser errors', !errors.length, errors)
} catch (error) {
  await page.screenshot({ path: out + '/failure.png', fullPage: true }); console.log((await page.locator('body').innerText()).slice(-4000)); check('browser check completed', false, error.stack)
} finally {
  const report = { date: '2026-10-27', source: 'current working tree after copy cleanup', checks, a11y, errors, passed: checks.filter(item => item.pass).length, total: checks.length }
  await fs.writeFile(out + '/browser-checks.json', JSON.stringify(report, null, 2) + '\n')
  await browser.close()
  console.log(`${report.passed}/${report.total} checks; ${a11y.length} accessibility groups`)
  if (report.passed !== report.total) process.exitCode = 1
}
