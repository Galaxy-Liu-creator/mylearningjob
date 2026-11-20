#!/usr/bin/env node
/**
 * 设计稿 ↔ 代码 令牌对齐工具
 *
 * 真值源：frontend/src/styles/tokens.css
 * 映射表：harness/tokens-map.json（人工维护，原型变量名 → app token 名，null 表示无对应）
 *
 * 三种状态：
 *   exact  原型值与 app 值完全一致
 *   drift  语义对应但取值不同 —— 落地时必然走样，须以 app 值为准
 *   gap    原型发明了 app 没有的变量 —— 要么补 token，要么删掉
 */
import fs from 'node:fs/promises';
import path from 'node:path';

/** 从 CSS / HTML 文本里抽 :root 与 html.dark 的变量表 */
export function extractVars(src) {
  const out = { root: {}, dark: {} };
  const re = /(^|[\s}>\/*])(:root|html\.dark)\s*\{([^}]*)\}/g;
  let m;
  while ((m = re.exec(src))) {
    const bucket = m[2] === ':root' ? out.root : out.dark;
    const body = m[3].replace(/\/\*[\s\S]*?\*\//g, '');
    for (const decl of body.split(';')) {
      const i = decl.indexOf(':');
      if (i < 0) continue;
      const name = decl.slice(0, i).trim();
      if (!name.startsWith('--')) continue;
      bucket[name] = decl.slice(i + 1).trim();
    }
  }
  return out;
}

/** 值归一化：#FFF → #ffffff，去空格，全小写 */
export function norm(v) {
  let s = String(v).trim().toLowerCase().replace(/\s+/g, ' ');
  const hex = s.match(/^#([0-9a-f]{3,4})$/);
  if (hex) s = '#' + hex[1].split('').map((c) => c + c).join('');
  const hex6 = s.match(/^#([0-9a-f]{6})([0-9a-f]{2})?$/);
  if (hex6) s = '#' + hex6[1] + (hex6[2] ?? '');
  return s;
}

const CSS_VALUE = (v) => norm(v).replace(/\s*,\s*/g, ',');
const FONT_VALUE = (v) => norm(v).replace(/\s*,\s*/g, ',').replace(/["']/g, '');

/** 字体栈按集合比较：顺序不同但同名即视为一致 */
function sameValue(name, a, b) {
  if (name === '--font' || name === '--serif') {
    const set = (v) => FONT_VALUE(v).replace(/^.*?:\s*/, '');
    const fam = (v) => new Set(FONT_VALUE(v).split(',').map((s) => s.trim()).filter(Boolean));
    const A = fam(a), B = fam(b);
    if (A.size !== B.size) return false;
    for (const f of A) if (!B.has(f)) return false;
    return true;
  }
  return CSS_VALUE(a) === CSS_VALUE(b);
}

export async function loadMap(repoRoot) {
  const mapPath = path.join(repoRoot, 'docs/design/harness/tokens-map.json');
  return JSON.parse(await fs.readFile(mapPath, 'utf8'));
}

export async function loadTokens(repoRoot, map) {
  const rel = map.tokens_css || 'frontend/src/styles/tokens.css';
  return extractVars(await fs.readFile(path.join(repoRoot, rel), 'utf8'));
}

/** 审一份原型，返回逐变量结论 */
export function audit(protoVars, tokenVars, map) {
  const rows = [];
  for (const [name, protoLight] of Object.entries(protoVars.root)) {
    const entry = Object.prototype.hasOwnProperty.call(map.map, name) ? map.map[name] : undefined;
    if (entry === undefined) {
      // 原型内置的 app 基准快照：由 base 校验负责，不算映射缺失
      if (tokenVars.root[name] !== undefined) continue;
      rows.push({ name, status: 'unmapped', token: null, note: '映射表里没有这个变量' });
      continue;
    }
    if (entry === null) {
      rows.push({ name, status: 'gap', token: null, light: protoLight, dark: protoVars.dark[name] ?? null });
      continue;
    }
    const spec = typeof entry === 'string' ? { token: entry } : entry;
    const target = spec.token;
    const protoDark = protoVars.dark[name];

    if (spec.mode === 'superseded') {
      rows.push({ name, status: 'superseded', token: target, note: spec.note, light: protoLight, dark: protoDark ?? null });
      continue;
    }
    if (spec.mode === 'scoped') {
      rows.push({ name, status: 'scoped', token: target, note: spec.note, light: protoLight, dark: protoDark ?? null });
      continue;
    }

    const appLight = tokenVars.root[target];
    const appDark = tokenVars.dark[target];
    if (appLight === undefined) {
      rows.push({ name, status: 'gap', token: target, note: `tokens.css 里没有 ${target}` });
      continue;
    }
    // 原型已经写成 var(--app-token)：自动跟随亮暗
    const ref = String(protoLight).match(/^var\(\s*(--[a-z0-9-]+)\s*\)$/i);
    if (ref && ref[1] === target) {
      rows.push({ name, status: 'aliased', token: target, light: { proto: protoLight, app: appLight, ok: true } });
      continue;
    }

    const lightOk = sameValue(name, protoLight, appLight);
    const darkOk = protoDark === undefined || protoDark === null ? true : (appDark !== undefined && sameValue(name, protoDark, appDark));
    rows.push({
      name,
      token: target,
      status: lightOk && darkOk ? 'exact' : 'drift',
      light: { proto: protoLight, app: appLight, ok: lightOk },
      dark: protoDark === undefined || protoDark === null ? null : { proto: protoDark, app: appDark ?? null, ok: darkOk },
    });
  }
  const count = (s) => rows.filter((r) => r.status === s).length;
  return {
    rows,
    summary: {
      total: rows.length,
      exact: count('exact'),
      aliased: count('aliased'),
      drift: count('drift'),
      gap: count('gap'),
      unmapped: count('unmapped'),
      superseded: count('superseded'),
      scoped: count('scoped'),
    },
  };
}

/** 生成给原型用的一致性层：变量名沿用原型，取值指向 app token */
export function renderAliasCss(rows, header, scopedScope = '.reading-float, .paper') {
  const alias = rows.filter((r) => r.token && (r.status === 'exact' || r.status === 'aliased'));
  const drift = rows.filter((r) => r.token && r.status === 'drift');
  const gaps = rows.filter((r) => !r.token || r.status === 'gap' || r.status === 'unmapped');
  const superseded = rows.filter((r) => r.status === 'superseded');
  const scoped = rows.filter((r) => r.status === 'scoped');
  const block = (list) => list.map((r) => `  ${r.name}: var(${r.token});`).join('\n');
  const gapLight = gaps.map((r) => `  ${r.name}: ${r.light?.proto ?? r.light ?? 'initial'}; /* GAP */`).join('\n');
  const darkVal = (r) => (typeof r.dark === 'string' ? r.dark : r.dark?.proto);
  const darkGaps = gaps.filter((r) => darkVal(r));
  const gapDark = darkGaps.map((r) => `  ${r.name}: ${darkVal(r)}; /* GAP */`).join('\n');
  const scopedLight = scoped.map((r) => `  ${r.token}: ${r.light?.proto ?? r.light};`).join('\n');
  const scopedDark = scoped.filter((r) => darkVal(r)).map((r) => `  ${r.token}: ${darkVal(r)};`).join('\n');
  const supersededNotes = superseded.map((r) => ` *   ${r.name} → ${r.token}：${r.note ?? '原型侧改写该声明'}`);
  return `/* ${header}
 * 用途：新版本原型在 <style> 最前面内联本文件，:root 里只保留 gap 变量。
 * 规则：原型不得再自行声明 --bg-page / --primary-* 这些 app 名字，也不得发明同义新名；
 *       本层之后不要再写 html.dark{...} 覆盖这些名字 —— 强调色会自动跟随 app 暗色值。
${supersededNotes.length ? ` *\n * 需要手工改写的声明：\n${supersededNotes.join('\n')} \n *\n` : ''} */

:root {
  /* 与 app 完全一致 */
${block(alias)}
  /* 语义对应但取值不同：统一改取 app 值（落地不再走样） */
${block(drift)}
${gapLight ? `  /* app 尚无对应 token —— 先维持原值，落地前必须决定：补 token 或删除 */\n${gapLight}` : ''}
}
${darkGaps.length ? `\nhtml.dark {\n  /* 仅 gap 变量需要暗色值；其余由 app token 自动翻转 */\n${gapDark}\n}\n` : ''}${scoped.length ? `
/* 组件级变量：只服务单个组件，不进全局令牌表 */
${scopedScope} {
${scopedLight}
}
html.dark ${scopedScope} {
${scopedDark}
}
` : ''}`;
}

/** 生成自包含的原型令牌层：app 基准快照 + 原型别名 + 组件级变量 */
export function renderPrototypeLayer(tokenVars, rows, header, scopedScope = '.reading-float, .paper') {
  const base = (vars, scheme) =>
    Object.entries(vars)
      .map(([k, v]) => `  ${k}: ${v};`)
      .join('\n') + `\n  color-scheme: ${scheme};`;
  const alias = rows.filter((r) => r.token && (r.status === 'exact' || r.status === 'aliased'));
  const drift = rows.filter((r) => r.token && r.status === 'drift');
  const gaps = rows.filter((r) => !r.token || r.status === 'gap' || r.status === 'unmapped');
  const superseded = rows.filter((r) => r.status === 'superseded');
  const scoped = rows.filter((r) => r.status === 'scoped');
  const lines = (list) => list.map((r) => `  ${r.name}: var(${r.token});`).join('\n');
  const gapLines = gaps.map((r) => `  ${r.name}: ${r.light?.proto ?? r.light ?? 'initial'}; /* GAP */`).join('\n');
  const darkVal = (r) => (typeof r.dark === 'string' ? r.dark : r.dark?.proto);
  const scopedLight = scoped.map((r) => `  ${r.token}: ${r.light?.proto ?? r.light};`).join('\n');
  const scopedDark = scoped.filter((r) => darkVal(r)).map((r) => `  ${r.token}: ${darkVal(r)};`).join('\n');
  const notes = superseded.map((r) => ` *   ${r.name} → ${r.token}：${r.note ?? '原型侧改写该声明'}`);
  return `/* ${header}
 * 自包含：前两段是 tokens.css 的基准快照（勿手改，改它等于分叉），第三段是原型别名层。
 * 规则：原型不得自行声明 app 名字（--bg-page / --primary-* …），也不得发明同义新名。
${notes.length ? ` *\n * 需要手工改写的声明：\n${notes.join('\n')} \n *\n` : ''} */

/* ---- 基准：frontend/src/styles/tokens.css 亮色 ---- */
:root {
${base(tokenVars.root, 'light')}
}

/* ---- 基准：tokens.css 暗色（html.dark 激活） ---- */
html.dark {
${base(tokenVars.dark, 'dark')}
}

/* ---- 原型别名层：变量名沿用原型，取值指向 app token ---- */
:root {
${lines(alias)}
${lines(drift)}
${gapLines ? `  /* app 尚无对应 token —— 落地前必须补 token 或删除 */\n${gapLines}\n` : ''}}
${scoped.length ? `
/* ---- 组件级变量：只服务单个组件，不进全局令牌表 ---- */
${scopedScope} {
${scopedLight}
}
html.dark ${scopedScope} {
${scopedDark}
}
` : ''}`;
}

/** 由映射表直接生成行：不依赖任何原型，保证生成结果幂等 */
export function rowsFromMap(map) {
  const rows = [];
  for (const [name, entry] of Object.entries(map.map)) {
    if (entry === null) {
      rows.push({ name, status: 'gap', token: null, light: { proto: null }, dark: null });
      continue;
    }
    const spec = typeof entry === 'string' ? { token: entry } : entry;
    const status = spec.mode === 'superseded' ? 'superseded' : spec.mode === 'scoped' ? 'scoped' : 'aliased';
    rows.push({
      name,
      status,
      token: spec.token,
      note: spec.note,
      light: { proto: spec.light ?? null },
      dark: spec.dark ? { proto: spec.dark } : null,
    });
  }
  return rows;
}

/** 检查某个原型目录：返回 {ok, report} */
export async function checkPrototype(repoRoot, targetDir, map) {
  const tokenVars = await loadTokens(repoRoot, map);
  const html = await fs.readFile(path.join(targetDir, 'index.html'), 'utf8');
  const protoVars = extractVars(html);
  const report = audit(protoVars, tokenVars, map);

  // 原型若内置了 app 基准快照，它必须与 tokens.css 逐值一致（防止原型悄悄分叉）
  const driftKeys = (a, b) => Object.keys(a).filter((k) => b[k] !== undefined && !sameValue(k, a[k], b[k]));
  const baseDrift = [
    ...driftKeys(protoVars.root, tokenVars.root).map((k) => ({ scope: 'light', name: k, proto: protoVars.root[k], app: tokenVars.root[k] })),
    ...driftKeys(protoVars.dark, tokenVars.dark).map((k) => ({ scope: 'dark', name: k, proto: protoVars.dark[k], app: tokenVars.dark[k] })),
  ];
  const baseChecked = Object.keys(tokenVars.root).filter((k) => protoVars.root[k] !== undefined).length;
  report.base = { checked: baseChecked, ok: baseDrift.length === 0, drift: baseDrift };

  const s = report.summary;
  const ok = s.drift === 0 && s.gap === 0 && s.unmapped === 0 && report.base.ok;
  return { ok, report };
}
