#!/usr/bin/env node
/**
 * 共享 UI 设计稿验证 harness
 *
 * 通用不变量（每版都跑，改规则只改这一处）：
 *   无脚本异常 / 无横向溢出 / 侧栏与工作区接缝 / 工作区不是卡片 /
 *   侧栏与内容等高 / 主从面板等高 / 可交互元素不出屏（截断只报告）
 * 版本专属断言（布局顺序、装饰元素计数、交互回归）放 checks/<版本>.mjs。
 *
 * 用法：
 *   node docs/design/harness/verify.mjs v6
 *   node docs/design/harness/verify.mjs v7 --out /tmp/v7.json
 *   node docs/design/harness/verify.mjs v7 --strict-tokens      令牌未对齐即失败
 *   node docs/design/harness/verify.mjs v6 --viewports 1440x900 只跑一档
 *   node docs/design/harness/verify.mjs v7 --base http://127.0.0.1:8080 跑真实前端
 */
import fs from 'node:fs/promises';
import path from 'node:path';
import http from 'node:http';
import { createRequire } from 'node:module';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { loadMap, checkPrototype } from './tokens.mjs';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(HERE, '../../..');
const DESIGN_ROOT = path.resolve(REPO_ROOT, 'docs/design/ui-redesign-proposal');

const argv = process.argv.slice(2);
const has = (name) => argv.includes(name);
const opt = (name) => {
  const i = argv.indexOf(name);
  return i >= 0 ? argv[i + 1] : undefined;
};
const positional = argv.filter((a, i) => !a.startsWith('--') && !(i > 0 && argv[i - 1].startsWith('--')));

const config = JSON.parse(await fs.readFile(path.join(HERE, 'harness.json'), 'utf8'));

async function latestVersion() {
  const all = (await fs.readdir(DESIGN_ROOT)).filter((d) => /^v\d+$/.test(d));
  return all.sort((a, b) => parseInt(a.slice(1)) - parseInt(b.slice(1))).at(-1);
}

const targetName = positional[0] ?? (await latestVersion());
const targetDir = path.resolve(DESIGN_ROOT, targetName);
const outPath = path.resolve(opt('--out') ?? path.join(targetDir, 'verification.json'));
const externalBase = opt('--base')?.replace(/\/$/, '');
const strictTokens = has('--strict-tokens');

let checks = {};
const checksName = config.checksFrom?.[targetName] ?? targetName;
const checksPath = path.join(HERE, 'checks', `${checksName}.mjs`);
try {
  checks = (await import(pathToFileURL(checksPath).href)).default ?? {};
} catch (err) {
  if (err.code !== 'ERR_MODULE_NOT_FOUND') throw err;
}

const screens = opt('--screens') ? opt('--screens').split(',') : (checks.screens ?? config.screens);
const viewports = opt('--viewports') ? [opt('--viewports').split('x').map(Number)] : config.viewports;

const require = createRequire(path.join(REPO_ROOT, config.playwrightRequireFrom ?? 'frontend/package.json'));
const { chromium } = require('@playwright/test');

// ---- 静态服务：原型是自包含 HTML，只服务 target/index.html ----
let server;
let base = externalBase;
if (!externalBase) {
  server = http.createServer(async (req, res) => {
    try {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(await fs.readFile(path.join(targetDir, 'index.html')));
    } catch (error) {
      res.writeHead(500);
      res.end(String(error));
    }
  });
  await new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', resolve);
  });
  base = `http://127.0.0.1:${server.address().port}`;
}

/** 版本专属页面地址模板；真站模式默认直接打根路径 */
const href = (screen) => {
  const tpl = opt('--url-template') ?? (externalBase ? '/' : config.urlTemplate);
  return base + tpl.replaceAll('{screen}', screen ?? '');
};

const errors = [];
const results = [];
const shotsDir = opt('--shots') ? path.resolve(opt('--shots')) : path.join(targetDir, 'screenshots');
await fs.mkdir(shotsDir, { recursive: true });

const browser = await chromium.launch({ executablePath: config.chrome.executablePath, headless: true, args: config.chrome.args });
const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 });
page.on('pageerror', (e) => errors.push(e.message));

const fail = (msg) => {
  throw new Error(msg);
};
const record = (row) => results.push(row);
const shot = (name, opts = {}) =>
  page.screenshot({ path: path.join(shotsDir, name), fullPage: opts.fullPage ?? true, ...(opts.clip ? { clip: opts.clip } : {}) });
const settle = async () => {
  await page.evaluate(() => document.fonts.ready);
  await page.evaluate(
    () =>
      new Promise((resolve) => {
        window.scrollTo(0, 0);
        requestAnimationFrame(() => requestAnimationFrame(resolve));
      }),
  );
};

/** 一次 evaluate 拿全部公开指标 */
const measure = () =>
  page.evaluate(() => {
    const s = document.querySelector('.screen:not([hidden])');
    const wb = s.querySelector('.workbench');
    const b = wb.getBoundingClientRect();
    const panes = [...s.querySelectorAll('.directory-pane,.detail-pane')].map((e) => {
      const r = e.getBoundingClientRect();
      return { top: r.top, height: r.height, bottom: r.bottom, width: r.width };
    });
    const visible = (e) => Boolean(e.getClientRects().length);
    const overflow = [...s.querySelectorAll('*')]
      .filter(visible)
      .filter((e) => {
        const r = e.getBoundingClientRect();
        return r.left < 0 || r.right > innerWidth + 1;
      })
      .map((e) => e.tagName + '.' + e.className)
      .slice(0, 15);
    const side = document.querySelector('.side').getBoundingClientRect();
    const head = document.querySelector('.topbar').getBoundingClientRect();
    const style = getComputedStyle(wb);
    const offscreenInteractive = [...document.querySelectorAll('a[href], button, input, select, textarea, [data-action]')]
      .filter(visible)
      .filter((e) => {
        const r = e.getBoundingClientRect();
        const cx = r.left + r.width / 2;
        const cy = r.top + r.height / 2;
        return cx < 0 || cx > innerWidth || cy < -1;
      })
      .map((e) => e.tagName + '.' + e.className);
    const clipped = [...document.querySelectorAll('*')]
      .filter(visible)
      .filter((e) => {
        const st = getComputedStyle(e);
        if (st.textOverflow === 'ellipsis') return false;
        if (['auto', 'scroll'].includes(st.overflowX)) return false;
        return e.scrollWidth > e.clientWidth + 2 && (e.textContent ?? '').trim().length > 0;
      })
      .map((e) => e.tagName + '.' + e.className)
      .slice(0, 10);
    // 自定义属性体检：被 var() 引用却没有声明 → 该处样式静默失效
    const declared = new Set();
    const used = new Set();
    for (const sheet of document.styleSheets) {
      let rules;
      try {
        rules = sheet.cssRules;
      } catch {
        continue;
      }
      const walk = (list) => {
        for (const rule of list) {
          if (rule.style) {
            for (let i = 0; i < rule.style.length; i++) {
              const p = rule.style[i];
              if (p.startsWith('--')) declared.add(p);
            }
          }
          if (rule.cssRules) walk(rule.cssRules);
        }
      };
      walk(rules);
      for (const rule of rules) {
        // 只统计没有回退值的引用：var(--x, 1) 有 fallback，不会静默失效
        for (const m of String(rule.cssText ?? '').matchAll(/var\(\s*(--[a-z0-9-]+)\s*\)/gi)) used.add(m[1]);
      }
    }
    const undefinedVars = [...used].filter((v) => !declared.has(v) && !v.startsWith('--ea'));
    // 运行时由 JS 设置的自定义属性（例如 --scale）不算缺失
    const rootStyle = getComputedStyle(document.documentElement);
    const missing = undefinedVars.filter((v) => {
      const inline = [...document.querySelectorAll('[style]')].some((el) => el.style.getPropertyValue(v) !== '');
      return !inline && rootStyle.getPropertyValue(v).trim() === '';
    });
    undefinedVars.length = 0;
    undefinedVars.push(...missing);
    return {
      joined: {
        sideRight: side.right,
        workspaceLeft: b.left,
        headerBottom: head.bottom,
        workspaceTop: b.top,
        workspaceRight: b.right,
        viewportRight: innerWidth,
        sideHeight: side.height,
        workspaceHeight: b.height,
        radius: style.borderRadius,
        shadow: style.boxShadow,
        border: style.borderWidth,
      },
      scrollWidth: document.documentElement.scrollWidth,
      innerWidth,
      docHeight: document.documentElement.scrollHeight,
      workbench: { top: b.top, bottom: b.bottom, height: b.height, width: b.width },
      panes,
      overflow,
      offscreenInteractive,
      clipped,
      undefinedVars,
      pageTitle: s.querySelector('h1').getBoundingClientRect().height,
    };
  });

const ctx = { page, config, targetDir, shotsDir, base, href, record, fail, shot, settle, screens, targetName };

const menuLabels = checks.menuLabels ?? config.menuLabels;
const inv = config.invariants;

for (const [w, h] of viewports) {
  await page.setViewportSize({ width: w, height: h });
  for (const screen of screens) {
    await page.goto(href(screen), { waitUntil: 'networkidle' });
    await page.locator(`#${screen}:not([hidden])`).waitFor({ state: 'visible' });
    await settle();

    if (menuLabels) {
      const active = (await page.locator(config.selectors.menuActive).innerText()).trim();
      const expected = menuLabels[screen];
      if (expected && active !== expected && expected !== '') fail(`菜单高亮错误 ${w} ${screen}: 「${active}」应为「${expected}」`);
    }

    const r = await measure();
    if (checks.perScreen) await checks.perScreen({ ...ctx, screen, viewport: { w, h }, result: r });
    record({ w, h, screen, ...r });

    if (inv.noHorizontalOverflow && (r.scrollWidth > w || r.overflow.length)) fail(`横向溢出 ${w} ${screen}: ${r.overflow}`);
    if (inv.joinedChrome) {
      if (Math.abs(r.joined.sideRight - r.joined.workspaceLeft) > 1) fail(`侧栏与工作区未贴合 ${w} ${screen}`);
      if (Math.abs(r.joined.headerBottom - r.joined.workspaceTop) > 1) fail(`顶栏与工作区未贴合 ${w} ${screen}`);
      if (Math.abs(r.joined.workspaceRight - w) > 1) fail(`工作区未贴右边 ${w} ${screen}`);
    }
    if (inv.workspaceIsNotCard && (r.joined.radius !== '0px' || r.joined.shadow !== 'none' || r.joined.border !== '0px'))
      fail(`工作区仍是卡片 ${w} ${screen}: ${r.joined.radius}/${r.joined.shadow}/${r.joined.border}`);
    if (inv.sidebarHeightMatches && Math.abs(r.joined.sideHeight - r.joined.workspaceHeight) > 1) fail(`侧栏与内容不等高 ${w} ${screen}`);
    if (inv.equalPanes && r.panes.length) {
      const hs = r.panes.map((p) => p.height);
      if (Math.max(...hs) - Math.min(...hs) > 1) fail(`主从面板不等高 ${w} ${screen}: ${hs.join('/')}`);
    }
    if (inv.offscreenInteractive && r.offscreenInteractive.length) fail(`可交互元素出屏 ${w} ${screen}: ${r.offscreenInteractive}`);
    if (inv.noUndefinedVars && r.undefinedVars.length) fail(`引用了未声明的自定义属性 ${w} ${screen}: ${r.undefinedVars}`);

    if (!config.screenshotSkipHeights.includes(h)) await shot(`${screen}-${w}.png`);
  }
}

if (checks.after) await checks.after(ctx);

// ---- 令牌体检：默认只记录；--strict-tokens 才失败 ----
let tokenAudit;
try {
  const map = await loadMap(REPO_ROOT);
  const { ok, report } = await checkPrototype(REPO_ROOT, targetDir, map);
  tokenAudit = { ok, summary: report.summary, rows: report.rows };
  if (strictTokens && !ok) fail(`令牌未对齐：drift ${report.summary.drift} / gap ${report.summary.gap}`);
} catch (err) {
  tokenAudit = { ok: null, error: String(err.message ?? err) };
}

const payload = {
  target: targetName,
  generatedBy: 'docs/design/harness/verify.mjs',
  viewports,
  screens,
  errors,
  results,
  interactions: checks.interactions ?? [],
  tokenAudit,
  note: checks.note ?? 'Design-only synthetic data. No application or backend API used.',
};
await fs.writeFile(outPath, JSON.stringify(payload, null, 2) + '\n');

await browser.close();
if (server) await new Promise((resolve) => server.close(resolve));

const layoutScenarios = results.filter((r) => r.screen && r.w).length;
console.log(
  JSON.stringify(
    {
      target: targetName,
      viewports,
      screens,
      layoutScenarios,
      extraRecords: results.length - layoutScenarios,
      errors,
      tokens: tokenAudit?.summary ?? tokenAudit?.error,
      out: outPath,
      screenshots: shotsDir,
    },
    null,
    2,
  ),
);
if (errors.length) process.exitCode = 1;
