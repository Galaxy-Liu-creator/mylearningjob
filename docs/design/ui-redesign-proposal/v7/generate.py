"""V7：令牌对齐，不改布局与交互。

从 V6 派生，只做四件事：
1) 用 harness 生成的令牌层（tokens.css 基准快照 + 原型别名）替换原型的 :root 与 html.dark 色板；
2) 删掉原型自造的 --shadow（投影色），改用 --shadow-float / --shadow-card 整套值；
3) 阅读预览的纸面色改为组件级变量 --reading-paper / --reading-ink；
4) 其余一切照抄 V6 —— 任何锚点缺失或重复都直接失败，不做静默降级。
"""
from pathlib import Path
import re

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent          # docs/design/ui-redesign-proposal
HARNESS = ROOT.parent / 'harness'
source = (ROOT / 'v6' / 'index.html').read_text()
LAYER = (HARNESS / 'tokens.prototype.css').read_text()


def sub_once(pattern: str, repl, text: str, label: str) -> str:
    """正则替换并要求命中次数恰为 1；否则抛错。"""
    new, n = re.subn(pattern, repl, text, count=0)
    if n != 1:
        raise SystemExit(f'{label}: 期望命中 1 次，实际 {n} 次')
    return new


def sub_n(pattern: str, repl, text: str, label: str, expected: int) -> str:
    new, n = re.subn(pattern, repl, text, count=0)
    if n != expected:
        raise SystemExit(f'{label}: 期望命中 {expected} 次，实际 {n} 次')
    return new


# 1) 旧色板 → 令牌层（令牌层自带 :root / html.dark / 组件级变量，故旧 dark 块整段删除）
source = sub_once(r':root\{[^}]*\}', lambda _m: LAYER.rstrip() + '\n', source, '替换 :root 色板')
source = sub_once(r'html\.dark\{[^}]*\}', '', source, '删除旧暗色色板')

# 2) --shadow 是「投影颜色」，无法作单值别名：换成整套投影
source = sub_n(r'0 18px 48px -24px var\(--shadow\)', 'var(--shadow-float)', source, '工作区投影', 1)
source = sub_n(r'0 4px 20px var\(--shadow\)', 'var(--shadow-card)', source, '顶栏投影', 1)
if 'var(--shadow)' in source:
    raise SystemExit('仍残留 var(--shadow)')

# 3) 阅读预览专属纸面色改为组件级变量
source = sub_n(r'var\(--paper-text\)', 'var(--reading-ink)', source, '纸面文字', 4)
source = sub_n(r'var\(--paper\)', 'var(--reading-paper)', source, '纸面底色', 4)
for stale in ('var(--paper)', 'var(--paper-text)'):
    if stale in source:
        raise SystemExit(f'仍残留 {stale}')

(HERE / 'index.html').write_text(source)
print(f'index.html 已生成：{len(source)} 字符')
