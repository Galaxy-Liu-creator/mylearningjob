// Targeted verification of the contrast corrections from the browser report.
import { createRequire } from 'node:module'
import fs from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
const root = fileURLToPath(new URL('../../../', import.meta.url)).replace(/\/$/, '')
const require = createRequire(root + '/frontend/package.json')
const { chromium } = require('playwright')
const out = root + '/.impeccable/review/batch-16-18'
const browser = await chromium.launch({ executablePath: '/usr/bin/google-chrome', headless: true, args: ['--no-sandbox'] })
const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' })
await page.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//, route => route.fulfill({ status: 200, contentType: 'text/css', body: '' }))
await page.route('**/api/import-tasks/22/preview', async route => {
  const response = await route.fetch(), body = await response.json()
  Object.assign(body.data, { canEdit: true, canPublish: true, status: 'REVIEWING' })
  await route.fulfill({ response, json: body })
})
const results = []
async function verify(name, screenshot) {
  await page.addScriptTag({ path: require.resolve('axe-core/axe.min.js') })
  const violations = await page.evaluate(async () => (await axe.run(document, { runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21aa'] } })).violations.map(v => ({ id: v.id, nodes: v.nodes.map(n => ({ target: n.target, summary: n.failureSummary })) })))
  results.push({ name: name + ' accessibility', pass: !violations.length, detail: violations })
  if (screenshot) await page.screenshot({ path: out + '/' + screenshot, fullPage: true })
}
try {
  for (const screen of ['result', 'preview', 'blocks', 'resources']) {
    await page.goto('http://127.0.0.1:5183/__ui-preview?screen=' + screen)
    await page.waitForSelector('main h1')
    await page.evaluate(() => localStorage.setItem('ea_theme', 'dark'))
    await page.reload()
    await page.waitForSelector(screen === 'result' ? '.answer-chip' : screen === 'resources' ? '.resource-row' : '.preview-file')
    await verify(screen + ' dark', screen + '-dark.png')
    if (screen === 'preview') {
      await page.getByRole('button', { name: '编辑第 1 题', exact: true }).click()
      await page.getByRole('dialog', { name: '编辑题目' }).waitFor()
      await verify('question editor dark', 'question-editor-dark.png')
    }
    if (screen === 'blocks') {
      await page.getByRole('button', { name: /^编辑 / }).first().click()
      await page.getByRole('dialog', { name: '编辑知识板块' }).waitFor()
      await verify('block editor dark', 'block-editor-dark.png')
      await page.getByRole('button', { name: '取消', exact: true }).click()
      await page.evaluate(() => localStorage.setItem('ea_theme', 'light'))
      await page.reload()
      await page.getByRole('button', { name: /^编辑 / }).first().click()
      await page.getByRole('dialog', { name: '编辑知识板块' }).waitFor()
      await verify('block editor light', 'block-editor-light.png')
    }
  }
  const report = JSON.parse(await fs.readFile(out + '/report.json', 'utf8'))
  await fs.writeFile(out + '/second-pass-report.json', JSON.stringify(report, null, 2))
  for (const result of results) {
    const index = report.checks.findIndex(c => c.name === result.name)
    if (index >= 0) report.checks[index] = result
    else report.checks.push(result)
    const a11y = report.accessibility.findIndex(c => c.name + ' accessibility' === result.name)
    const record = { name: result.name.replace(/ accessibility$/, ''), violations: result.detail }
    if (a11y >= 0) report.accessibility[a11y] = record
    else report.accessibility.push(record)
  }
  report.passed = report.checks.filter(c => c.pass).length
  report.failed = report.checks.filter(c => !c.pass).length
  await fs.writeFile(out + '/contrast-report.json', JSON.stringify(results, null, 2))
  await fs.writeFile(out + '/report.json', JSON.stringify(report, null, 2))
  console.log(JSON.stringify({ passed: report.passed, failed: report.failed, contrast: results }))
} finally { await browser.close() }
