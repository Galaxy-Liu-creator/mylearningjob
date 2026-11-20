"""V4 design-only: edge-to-edge canvas joined directly to the sidebar.
Keep V3 intact; inherit its content and prototype interactions, not its card shell.
"""
from pathlib import Path
import json

HERE = Path(__file__).resolve().parent
source = (HERE.parent / 'v3' / 'index.html').read_text()

CSS = r'''
/* One continuous application surface: header + nav + work area. */
html body, html.dark body {
  background: var(--surface);
  background-image: none;
}
.topbar {
  background: var(--surface);
  box-shadow: none;
  backdrop-filter: none;
  border-bottom-color: var(--line);
}
.shell {
  background: var(--surface);
  align-items: stretch;
}
.side {
  background: var(--surface);
  box-shadow: none;
  border-right: 1px solid var(--line);
}
.side a.on {
  background: var(--tint);
  box-shadow: inset 2px 0 var(--green);
}
main {
  display: flex;
  align-items: stretch;
  padding: 0;
  background: var(--surface);
}
.screen {
  display: flex;
  flex: 1 1 auto;
  min-width: 0;
  width: 100%;
  max-width: none;
  margin: 0;
  min-height: calc(100svh - 64px);
}
.screen > .workbench {
  flex: 1 1 auto;
  width: 100%;
  min-width: 0;
  min-height: calc(100svh - 64px);
  border: 0;
  border-radius: 0;
  box-shadow: none;
  background: var(--surface);
  backdrop-filter: none;
  overflow: visible;
}
.workbench h2 { font-size: 19px; }
.button.primary { box-shadow: none; background-image: none; }
.button.secondary { box-shadow: none; }

/* Security: open form area above a full-width login ledger. */
.security-sheet { display: flex; flex-direction: column; }
.security-upper {
  grid-template-columns: minmax(0, 1.5fr) minmax(310px, 1fr);
}
.password-area { padding: 36px 40px 30px; }
.password-area .section-head { max-width: 610px; }
.password-area .pwd-form { max-width: 610px; }
.account-rail {
  background: none;
  padding: 36px 36px 30px;
  border-left: 1px solid var(--line);
}
.account-rail > h3 { font-size: 16px; }
.binding-item { margin-top: 22px; }
.mail-mark {
  background: none;
  border: 0;
  border-radius: 0;
  box-shadow: none;
  width: 26px;
  justify-content: start;
}
.binding-form { max-width: 340px; }
.binding-desc { max-width: 34em; }
.password-policy { max-width: 340px; }
.login-area { flex: 1; padding: 26px 40px 22px; }
.login-list th {
  border-top: 0;
  background: none;
  padding: 10px 12px;
  border-bottom: 1px solid var(--line);
}
.login-list th:first-child, .login-list th:last-child { border-radius: 0; }
.login-list td { padding-block: 12px; }
.login-list tbody tr:hover { background: var(--tint); }
.danger-row { padding: 18px 40px; }

/* Preferences: control rows and a typeset reading column, no paper card. */
.preference-sheet {
  grid-template-columns: minmax(0, 1.5fr) minmax(350px, 1fr);
}
.preference-controls { padding: 36px 40px 38px; }
.preference-block + .preference-block { margin-top: 26px; padding-top: 26px; }
.theme-grid { gap: 18px; }
.theme-choice {
  padding: 0;
  border: 0;
  border-radius: 0;
  background: none;
  box-shadow: none;
}
.theme-choice.selected, .theme-choice:hover { box-shadow: none; }
.theme-mini { border-radius: 5px; aspect-ratio: 1.9; }
.theme-choice.selected .theme-mini {
  border-color: var(--green);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--green) 12%, transparent);
}
.theme-caption { padding: 12px 0 0; }
.theme-choice.selected .theme-caption { color: var(--green-hi); }
.preview-rail {
  background: none;
  padding: 36px 38px;
  border-left: 1px solid var(--line);
}
.preview-toolbar { padding: 0 0 28px; }
.paper {
  flex: 0 1 auto;
  background: none;
  color: var(--text);
  border: 0;
  border-radius: 0;
  box-shadow: none;
  padding: 0;
  max-width: 440px;
}
.paper:before { display: none; }
.paper h3 {
  margin-top: 3px;
  margin-bottom: 24px;
  font-size: calc(25px * var(--scale, 1));
  line-height: 1.65;
}
.paper > p { font-size: calc(14px * var(--scale, 1)); line-height: 2.15; }
.paper h4 { margin-top: 32px; }
.paper-list li { padding: 16px 0; border-bottom-color: var(--soft-line); }
.paper-list p { font-size: calc(13px * var(--scale, 1)); }
.paper-footer { padding-top: 26px; margin-top: 12px; }
.preview-bottom { margin-top: 26px; padding-top: 18px; border-top: 1px solid var(--soft-line); max-width: 440px; }

/* Directory is a second navigation rail, not a detached card. */
.category-workspace {
  grid-template-columns: 260px minmax(0, 1fr);
}
.directory-pane, .detail-pane { background: var(--surface); }
.directory-head, .detail-toolbar { min-height: 78px; }
.directory-head { padding: 24px 20px 18px; border-bottom: 1px solid var(--soft-line); margin-bottom: 20px; }
.directory-head .icon-btn { border: 0; background: none; }
.tree-node { border-radius: 5px; }
.tree-node.selected {
  background: var(--tint);
  box-shadow: none;
}
.directory-footer { background: none; }
.detail-toolbar { padding-inline: 36px; }
.course-info { padding: 30px 36px 26px; }
.course-info h2 { font-size: 23px; }
.course-symbol { background: none; border: 0; border-radius: 0; box-shadow: none; width: 28px; }
.course-identity { gap: 12px; }
.chapter-block, .empty-children { padding: 0 36px 28px; }
.chapter-table {
  border: 0;
  border-radius: 0;
  overflow: visible;
}
.chapter-table th { background: none; padding: 13px 10px; }
.chapter-table td { background: none; padding: 19px 10px; }
.chapter-table tbody tr:hover td { background: var(--tint); }
.detail-footer { background: none; padding-inline: 36px; }
.edit-content { padding: 30px 36px; }
.edit-fields { max-width: 720px; }
.edit-submit { max-width: 720px; }
.empty-box { background: none; border: 0; border-radius: 0; border-bottom: 1px solid var(--soft-line); min-height: 130px; }

@media (min-width: 1700px) {
  .screen { max-width: none; }
  .password-area, .preference-controls { padding: 44px 54px; }
  .account-rail, .preview-rail { padding: 44px 48px; }
  .login-area { padding: 30px 54px; }
  .danger-row { padding-inline: 54px; }
  .theme-grid { max-width: 680px; }
  .theme-mini { aspect-ratio: 2.1; }
  .preference-sheet { grid-template-columns: minmax(0, 1.5fr) minmax(350px, 1fr); }
  .category-workspace { grid-template-columns: 280px minmax(0, 1fr); }
  .detail-toolbar, .detail-footer { padding-inline: 48px; }
  .course-info, .edit-content { padding-inline: 48px; }
  .chapter-block, .empty-children { padding-inline: 48px; }
}
@media (max-width: 1180px) {
  main { padding: 0; }
  .password-area, .preference-controls { padding: 28px 26px; }
  .account-rail, .preview-rail { padding: 28px 24px; }
  .security-upper { grid-template-columns: minmax(0, 1.45fr) minmax(265px, 1fr); }
  .preference-sheet { grid-template-columns: minmax(0, 1.45fr) minmax(290px, 1fr); }
  .theme-grid { gap: 11px; }
  .login-area { padding: 24px 26px; }
  .danger-row { padding: 17px 26px; }
  .preview-toolbar { padding-bottom: 24px; }
  .paper h3 { font-size: calc(23px * var(--scale, 1)); }
  .paper > p { font-size: calc(13px * var(--scale, 1)); }
  .category-workspace { grid-template-columns: 224px minmax(0, 1fr); }
  .directory-head { padding-inline: 15px; }
  .detail-toolbar, .detail-footer { padding-inline: 24px; }
  .course-info, .edit-content { padding-inline: 24px; }
  .chapter-block, .empty-children { padding-inline: 24px; }
}
@media (max-width: 860px) {
  .security-upper, .preference-sheet { grid-template-columns: minmax(0, 1fr); }
  .account-rail, .preview-rail { border-left: 0; border-top: 1px solid var(--line); }
  .category-workspace { grid-template-columns: 210px minmax(0, 1fr); }
}
'''

source = source.replace('</style>', '\n' + CSS + '\n</style>', 1)
source = source.replace('V3 设计预览', 'V4 一体式设计预览')
source = source.replace('>设计预览</span>', '>一体式设计预览</span>')
(HERE / 'index.html').write_text(source)
print(json.dumps({'file':str(HERE/'index.html'),'bytes':len(source.encode()),'source_unchanged':'v3'},ensure_ascii=False))
