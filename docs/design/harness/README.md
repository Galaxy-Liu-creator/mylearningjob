# 设计稿验证 harness

一个版本一份的 `verify.mjs` 已经分叉成 4 份（v3–v6 的 md5 全不同，v5→v6 实际只差端口号和两条断言）。
从 V7 起共用这一份：**通用不变量在这里，版本专属断言在 `checks/<版本>.mjs`。**

## 命令

```bash
# 1. 生成令牌层（幂等：只读 tokens-map.json + tokens.css，不依赖任何原型）
node docs/design/harness/build-tokens.mjs

# 2. 令牌体检：原型变量 vs frontend/src/styles/tokens.css
node docs/design/harness/build-tokens.mjs --check v7
node docs/design/harness/build-tokens.mjs --check      # 体检最新版本

# 3. 布局验证（4 视口 × 4 屏 + 本版 checks 里的交互与 zoom）
node docs/design/harness/verify.mjs v7 --strict-tokens

# 4. 跑真实前端（不启静态服务，直接打 dev server）
node docs/design/harness/verify.mjs v7 --base http://127.0.0.1:5173 --url-template /categories
```

常用参数：`--out <path>`、`--shots <dir>`、`--viewports 1440x900`、`--screens security,preference`、`--url-template`、`--strict-tokens`（令牌未对齐即失败）。

## 目录

```
harness/
├── verify.mjs            共享 harness：静态服务 → Chrome → 通用不变量 → verification.json
├── harness.json          视口、菜单文案、选择器、不变量开关、checksFrom（版本继承）
├── checks/v6.mjs         V6 专属断言 + 交互回归（V7 通过 checksFrom 继承同一份）
├── tokens.mjs            令牌解析、比对、令牌层生成
├── tokens-map.json       唯一的映射真值：原型变量 → app token（含 superseded / scoped）
├── build-tokens.mjs      生成 / 体检
├── tokens.prototype.css  自包含令牌层：tokens.css 基准快照 + 原型别名 + 组件级变量
└── tokens-report.json    最近一次生成的完整结论
```

## 令牌状态

| 状态 | 含义 | 会让 `--strict-tokens` 失败 |
|---|---|---|
| `exact` | 原型值与 app 值完全一致 | 否 |
| `aliased` | 原型已写成 `var(--app-token)`，自动跟随亮暗 | 否 |
| `drift` | 语义对应但取值不同，落地必然走样 | 是 |
| `gap` | app 没有对应 token | 是 |
| `unmapped` | 映射表里没有这个变量（且不是 app 令牌） | 是 |
| `superseded` | 无法用单值别名表达，原型侧必须改写该声明 | 否（但需人工改） |
| `scoped` | 只服务单个组件，做成组件级变量 | 否 |

另有 **base 校验**：原型若内嵌了 `tokens.css` 基准快照，必须与 `tokens.css` 逐值一致（防止原型悄悄分叉）；不通过同样会让 `--strict-tokens` 失败。

## 通用不变量（每版都跑）

| 规则 | 断言 |
|---|---|
| 无脚本异常 | `pageerror` 为空 |
| 无横向溢出 | `scrollWidth ≤ 视口宽`，且没有元素越出左右边界 |
| 侧栏接缝 | 侧栏右 = 工作区左；顶栏底 = 工作区顶；工作区右 = 视口右 |
| 去卡片化 | 工作区圆角 `0px`、无阴影、无描边 |
| 等高 | 侧栏高度 = 内容高度；主从两栏高度差 ≤ 1px |
| 可交互可达 | 按钮/链接/输入框中心点不得出屏（AGENTS.md「不以隐藏溢出掩盖截断」） |
| 无未声明变量 | `var(--x)` 引用的自定义属性必须已声明；`var(--x, 兜底)` 不算（有兜底不会静默失效）；运行时由 JS 设置的（如 `--scale`）不算 |
| 文本截断 | 只记录到 `clipped`，不失败（用于人工判断） |

最后一条是 V7 期间加的：令牌层一次生成缺陷（组件级变量漏生成）会让纸面背景静默变透明，而所有布局断言照样通过。现在会被直接拦下。

改规则只改 `harness.json` 或 `verify.mjs` 一处，不再逐版本复制。

## 规则

1. **新版本目录不要再放 `verify.mjs`。** 跑 `node docs/design/harness/verify.mjs vN`；需要 V6 的专属断言就在 `harness.json` 的 `checksFrom` 里加一行 `"vN": "v6"`。
2. **版本专属的东西放 `checks/vN.mjs`。** 它 `export default { screens, menuLabels, interactions, perScreen(), after() }`；不给文件就用 `harness.json` 的默认值。
3. **原型不许自己发明颜色变量。** 内联 `tokens.prototype.css`（它自带 tokens.css 基准快照），`:root` 里只保留 gap 变量，不要再写 `html.dark{...}` 覆盖色值（app token 会自动翻转）。
4. **改令牌先改 `tokens-map.json`，再跑 `build-tokens.mjs`，再重新生成原型。** 生成器只读映射表 + `tokens.css`，不会因为"最新版本已经是别名"而生成出残缺的层。
5. **只在单个组件里用的皮肤色**（如纸面）在映射表里写 `"mode": "scoped"` 并给 `light`/`dark`，不要塞进全局 `tokens.css`。

## 当前基线

| 版本 | 令牌 | 布局 |
|---|---|---|
| V6（冻结，评审基准） | exact 8 / drift 12 / gap 0 / superseded 1 / scoped 2 | 18 条记录，0 错误 |
| V7（令牌对齐版） | aliased 20 / drift 0 / gap 0，基准快照逐值一致 | 18 条记录，0 错误；16 个场景 `docHeight` 与 V6 完全一致 |

V6 的 12 个 drift 集中在暗色（9 项）与亮色的 `--muted` / `--line` / `--gold` / `--danger`；V7 按"以 app 令牌为准"归位，因此暗色截图与 V6 差异 65%，亮色 1.4%–4.4%。

V6 期间 gap 的 7 个变量已处理：`--soft-line` / `--rail` / `--rim` / `--glass` 进全局（新增 `--border-100`、`--surface-sunken`、`--rim-highlight`、`--surface-glass`），`--shadow` 改为 `--shadow-float` 整套值，`--paper` / `--paper-text` 降为组件级 `--reading-paper` / `--reading-ink`。

## 等价性验证

harness 建成时对 V6 跑过一次，与 `v6/verify.mjs` 逐字段比对：

- 场景键（视口 × 屏 × zoom）18 条，**完全一致**
- `scrollWidth` / `innerWidth` / `docHeight` / `joined.*` **零数值差异**
- 两侧 `errors` 均为空

即：换用共享 harness 不降低任何既有门禁强度。

## 已知限制

- harness 假定原型沿用 `#<screen>` + `.workbench` + `.side` + `.topbar` 这套 DOM 骨架；换骨架要改 `measure()`。
- `pageTitle` 取 `h1` 高度，页面若没有 `h1` 会抛错——这是有意为之（AGENTS.md 要求保留隐藏语义标题）。
- 真站模式默认打 `/`，多路由页面用 `--url-template` 指定。
- 像素级比对没有内置（当前用 PIL/ImageChops 手跑）；要进流水线应做成 `--baseline v6` 的对比模式。
