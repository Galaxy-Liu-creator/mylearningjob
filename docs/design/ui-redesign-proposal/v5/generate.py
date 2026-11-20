"""V5 draft only: keep categories intact; rearrange security and float reading proof."""
from pathlib import Path
import re
import json

HERE = Path(__file__).resolve().parent
source = (HERE.parent / 'v4' / 'index.html').read_text()

def replace_once(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f'Expected one replacement, found {text.count(old)}: {old[:80]}')
    return text.replace(old, new, 1)

# Reuse the existing binding form and all its interaction hooks, but move it below the password row.
rail_match = re.search(r'<aside class="account-rail">(.*?)</aside>', source, re.S)
if not rail_match:
    raise ValueError('Existing email binding rail not found')
rail_body = rail_match.group(1)
policy_marker = '<div class="password-policy">'
if rail_body.count(policy_marker) != 1:
    raise ValueError('Expected password policy inside original binding rail')
binding_body = rail_body.split(policy_marker)[0]
binding_body = replace_once(binding_body, '<h3>账号绑定</h3>', '<header class="binding-heading"><h3>邮箱绑定</h3></header>')
binding_body = '<section class="email-binding" aria-label="邮箱绑定">' + binding_body + '</section>'

policy = '''<aside class="password-guidance" aria-labelledby="password-guidance-title">
  <h3 id="password-guidance-title">密码安全要求</h3>
  <dl class="password-rules">
    <div><dt>长度与可用字符</dt><dd>12–128 位，可使用大小写英文字母、数字及 <code>#</code> <code>&amp;</code> <code>_</code>，不接受空格或其他字符。</dd></div>
    <div><dt>避免关联账号信息</dt><dd>不要包含用户名、昵称、邮箱前缀或 EliteAcademy 等产品信息。</dd></div>
    <div><dt>达到健壮性等级</dt><dd>管理员与审核员需达到“很强”；普通账号至少达到“强”。</dd></div>
    <div><dt>检查已泄露密码</dt><dd>提交时由服务端进行泄露密码检查，本地强度结果不替代服务端校验。</dd></div>
  </dl>
</aside>'''
source = source[:rail_match.start()] + policy + source[rail_match.end():]
source = replace_once(source, '  </div>\n  <section class="login-area">', '  </div>\n' + binding_body + '\n  <section class="login-area">')

# Float the entire preview (toolbar + reading sample + size note), not the settings page itself.
preview_match = re.search(r'<aside class="preview-rail">(.*?)</aside>', source, re.S)
if not preview_match:
    raise ValueError('Reading preview not found')
preview = '<aside class="preview-rail"><div class="reading-float">' + preview_match.group(1) + '</div></aside>'
source = source[:preview_match.start()] + preview + source[preview_match.end():]

CSS = r'''
/* Security: password and policy share a row, binding is the next horizontal section. */
#security .security-upper {
  grid-template-columns: minmax(0, 1.5fr) minmax(310px, 1fr);
}
#security .password-area { padding: 36px 40px 30px; }
.password-guidance {
  padding: 36px 36px 30px;
  border-left: 1px solid var(--line);
  min-width: 0;
}
.password-guidance > h3 { font-size: 15px; font-weight: 600; margin-bottom: 20px; }
.password-rules { display: grid; gap: 17px; max-width: 400px; }
.password-rules dt { color: var(--text); font-size: 12px; font-weight: 500; margin-bottom: 5px; }
.password-rules dd { color: var(--muted); font-size: 12px; line-height: 1.9; margin: 0; }
.password-rules code { font-family: var(--font); color: var(--text); white-space: nowrap; }
.email-binding {
  display: grid;
  grid-template-columns: minmax(130px, .55fr) minmax(0, 1.8fr) auto;
  gap: 8px 28px;
  align-items: center;
  padding: 23px 40px;
  border-top: 1px solid var(--line);
}
.binding-heading { grid-column: 1; grid-row: 1 / 3; }
.binding-heading h3 { font-size: 15px; font-weight: 600; }
.email-binding .binding-item { grid-column: 2; grid-row: 1; margin: 0; gap: 10px; }
.email-binding .binding-item > div { display: flex; align-items: center; gap: 15px; }
.email-binding .binding-item h3 { font-size: 13px; font-weight: 500; }
.email-binding .mail-mark { width: 24px; height: 24px; }
.email-binding .binding-desc { grid-column: 2; grid-row: 2; margin: 0 0 0 34px; font-size: 12px; }
.email-binding #binding-start { grid-column: 3; grid-row: 1 / 3; }
.email-binding .binding-form { grid-column: 2 / 4; grid-row: 3; margin-top: 8px; width: 100%; max-width: 540px; }
#security .login-area { flex: 1; padding-top: 23px; padding-bottom: 16px; }
#security .login-list td { padding-block: 10px; }

/* Preview exception: a single raised reading card on a quiet tinted canvas. */
#preference .preview-rail {
  background: var(--page);
  background-image: radial-gradient(ellipse 120% 65% at 80% 10%, color-mix(in srgb, var(--selected) 65%, transparent), transparent 80%);
  padding: 34px 30px 40px;
  border-left: 1px solid var(--line);
  align-items: stretch;
}
.reading-float {
  position: sticky;
  top: 28px;
  align-self: start;
  width: 100%;
  max-width: 500px;
  margin-inline: auto;
  padding: 26px 28px 24px;
  border: 1px solid color-mix(in srgb, var(--gold) 15%, var(--line));
  border-radius: 16px;
  background: var(--paper);
  box-shadow: 0 3px 6px #18392a05, 0 16px 36px -16px #244E4330, inset 0 1px var(--rim);
}
html.dark .reading-float {
  box-shadow: 0 4px 8px #010a0820, 0 20px 44px -18px #010a0870, inset 0 1px var(--rim);
}
.reading-float .preview-toolbar { padding-bottom: 25px; }
.reading-float .paper { max-width: none; padding: 0; background: none; border: 0; box-shadow: none; border-radius: 0; }
.reading-float .paper h3 { font-size: calc(24px * var(--scale, 1)); margin-top: 2px; margin-bottom: 18px; }
.reading-float .paper > p { font-size: calc(13px * var(--scale, 1)); line-height: 2.05; }
.reading-float .paper h4 { margin-top: 25px; }
.reading-float .paper-list li { padding: 13px 0; }
.reading-float .paper-list p { font-size: calc(12px * var(--scale, 1)); }
.reading-float .paper-footer { padding-top: 20px; margin-top: 9px; }
.reading-float .preview-bottom { margin-top: 20px; padding-top: 15px; max-width: none; }

@media(min-width:1700px) {
  #security .password-area { padding: 44px 54px 36px; }
  .password-guidance { padding: 44px 48px 36px; }
  .email-binding { padding: 25px 54px; }
  #preference .preview-rail { padding: 42px 44px; }
  .reading-float { padding: 32px 36px 28px; }
}
@media(max-width:1180px) {
  #security .security-upper { grid-template-columns: minmax(0, 1.45fr) minmax(280px, 1fr); }
  #security .password-area { padding: 28px 26px; }
  .password-guidance { padding: 28px 24px; }
  .password-guidance > h3 { margin-bottom: 16px; }
  .password-rules { gap: 14px; }
  .password-rules dd { font-size: 11px; }
  .email-binding { padding: 22px 26px; grid-template-columns: 105px minmax(0, 1fr) auto; gap: 8px 18px; }
  #preference .preview-rail { padding: 24px 18px 32px; }
  .reading-float { padding: 22px 20px; border-radius: 13px; }
  .reading-float .paper h3 { font-size: calc(21px * var(--scale, 1)); }
  .reading-float .paper > p { font-size: calc(12px * var(--scale, 1)); }
}
@media(max-width:860px) {
  #security .security-upper { grid-template-columns: minmax(0, 1fr); }
  .password-guidance { border-left: 0; border-top: 1px solid var(--line); }
  .reading-float { position: static; }
}
'''

source = replace_once(source, '</style>', '\n' + CSS + '\n</style>')
source = source.replace('V4 一体式设计预览', 'V5 设计预览')
source = source.replace('>一体式设计预览</span>', '>设计预览 V5</span>')

# Category markup must remain exactly as approved in V4.
prior = (HERE.parent / 'v4' / 'index.html').read_text()
for screen in ['categories', 'edit']:
    marker = f'<section class="screen" id="{screen}"'
    def screen_html(doc):
        start = doc.index(marker)
        next_screen = doc.find('<section class="screen"', start + len(marker))
        end = next_screen if next_screen != -1 else doc.index('</main>', start)
        return doc[start:end]
    if screen_html(prior) != screen_html(source):
        raise ValueError(f'Category state changed: {screen}')

(HERE / 'index.html').write_text(source)
print(json.dumps({'file':str(HERE/'index.html'),'bytes':len(source.encode()),'categories_unchanged':True},ensure_ascii=False))
