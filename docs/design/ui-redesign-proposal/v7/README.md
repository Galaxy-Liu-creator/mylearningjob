# V7：令牌对齐（无布局改动）

把 V6 的原型色板换成 `frontend/src/styles/tokens.css` 的令牌层。**布局、交互、文案与 V6 逐像素同构**，只有色值与变量名变了。

## 为什么要这一版

V6 之前，原型自带 23 个颜色变量，其中 13 个与 `tokens.css` 取值不同、7 个 app 根本没有对应令牌。实现时只能人肉翻译，走样是无声的。V7 让原型和产品用同一批名字，`--strict-tokens` 从此能卡住"发明变量"。

## 改了什么

1. **色板换成令牌层**：`:root` 里先放 `tokens.css` 的基准快照（40 个令牌），再放原型别名层（`--page: var(--bg-page)` 这种）。`html.dark` 不再单独维护一套色值，直接跟随 app 的暗色令牌。
2. **删掉原型自造的 `--shadow`**：它是"投影颜色"，无法作单值别名。顶栏改用 `--shadow-card`，工作区改用 `--shadow-float`（新增的整套投影令牌）。
3. **阅读预览纸面改为组件级变量**：`--paper` / `--paper-text` → `--reading-paper` / `--reading-ink`，只在 `.reading-float, .paper` 作用域内定义，不进全局令牌表。
4. **`tokens.css` 新增 5 个令牌**：`--border-100`（第二层分隔线）、`--surface-sunken`（凹陷底）、`--surface-glass`（半透明外壳）、`--rim-highlight`（1px 内高光）、`--shadow-float`（浮起投影）。
5. **字体栈改为 CJK 面优先**：`--font-body` 首个家族改为 `"Noto Sans CJK SC"`。原因见下。

## 一个被对齐过程暴露的产品缺陷

`tokens.css` 原来的 `--font-body: "Noto Sans SC", "PingFang SC", "Microsoft YaHei", sans-serif`。本机没装前三个，fontconfig 会把 "Noto Sans SC" 替换成非 CJK 面（实测同一串中文宽 344px，而 `"Noto Sans CJK SC"` 是 344.9px），换行点因此变化：账号与安全页在 1024 宽下整页 927 → 948px（+21px），其中密码规则列表从 285 → 305.9px。

所以顺序改成 `"Noto Sans CJK SC", "Noto Sans SC", ...`：Linux 上直接命中 CJK 面，Windows/macOS 上前者不存在时仍回落到雅黑/PingFang，行为不变。改完 16 个场景的 `docHeight` 与 V6 **完全一致**。

## 没变的部分

- 布局：16 个场景（4 视口 × 4 屏）的 `docHeight`、工作区高度、主从面板高度与 V6 逐项相同。
- 交互：侧栏切换、字号预览、亮暗切换、目录筛选、编辑态、删除弹窗、绑定展开/取消、CSS zoom 0.8/1.25 全部通过。
- 装饰：阅读卡片的 4 个角花、1 个徽饰、圆角与留白断言不变。

## 与 V6 的像素差异

| 范围 | 差异占比 | 来源 |
|---|---|---|
| 亮色整页（1024/1440/1920） | 1.4% – 4.4% | `--muted`、`--line`、`--gold`、`--danger` 四组色值归位 |
| 暗色整页 | 65.5% | **暗色 9 个色值整体归位**（见下） |
| 阅读卡细节（暗/亮） | 7.2% / 3.6% | 纸面组件变量与金色系 |

暗色差异大是因为 V6 的暗色是原型自造的一套：`--bg-surface` `#152825`（app `#122522`）、`--primary-600` `#57C3AD`（app `#3bae9c`）、`--primary-100` `#224B40`（app `#183a34`）、`--border-200` `#314E44`（app `#26433d`）、`--danger-600` `#EF9B8F`（app `#e07b72`）等 9 项。这一版按"以 app 令牌为准"处理；若要保留 V6 的暗色调，应反向改 `tokens.css` 的暗色值，而不是在原型里另存一套。

## 文件与验证

- `index.html`：由 `generate.py` 从 `v6/index.html` 派生（锚点缺失或重复即失败）。
- `generate.py`：读 `../harness/tokens.prototype.css` 令牌层，做 4 组带次数断言的替换。
- `verification.json` / `screenshots/`：共享 harness 产出，18 条记录、0 错误。
- 令牌体检：`exact 0 / aliased 20 / drift 0 / gap 0`，基准快照与 `tokens.css` 逐值一致。

## 复现

```bash
node docs/design/harness/build-tokens.mjs          # 先从 tokens-map.json 生成令牌层
cd docs/design/ui-redesign-proposal/v7 && python3 generate.py
node docs/design/harness/verify.mjs v7 --strict-tokens
```
