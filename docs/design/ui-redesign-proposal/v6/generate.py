"""V6 design-only: ornamental frame for the reading preview; freeze all other surfaces."""
from pathlib import Path
import json

HERE = Path(__file__).resolve().parent
source = (HERE.parent / 'v5' / 'index.html').read_text()

def once(old,new):
    global source
    if source.count(old)!=1:
        raise ValueError(f'Expected one anchor, got {source.count(old)}: {old[:70]}')
    source=source.replace(old,new,1)

corner = '''<svg viewBox="0 0 40 40" fill="none" aria-hidden="true"><path d="M2 37V11a9 9 0 0 1 9-9h26"/><path d="M9 28V15a6 6 0 0 1 6-6h13"/><path d="M2 22c7 0 7-7 7-7s0-6 6-6c0 0 7 0 7-7"/><path d="m8 8 4-4 4 4-4 4z"/><circle cx="2" cy="34" r="1.1"/><circle cx="34" cy="2" r="1.1"/></svg>'''
decoration = '<span class="book-frame" aria-hidden="true">'+''.join(f'<span class="frame-corner corner-{p}">{corner}</span>' for p in ['tl','tr','bl','br'])+'''<span class="frame-crest"><svg viewBox="0 0 100 18" fill="none"><path d="M2 9h29m38 0h29"/><path d="m40 9 10-7 10 7-10 7z"/><path d="m46 9 4-3 4 3-4 3z"/><circle cx="33" cy="9" r="1.3"/><circle cx="67" cy="9" r="1.3"/></svg></span><span class="frame-base"><svg viewBox="0 0 80 14" fill="none"><path d="M2 7h26m24 0h26"/><path d="m34 7 6-5 6 5-6 5z"/></svg></span></span>'''
once('<div class="reading-float">','<div class="reading-float">'+decoration)

CSS=r'''
/* The ornament belongs exclusively to the reading proof, not the application chrome. */
#preference .reading-float {
  --frame-gold: #ae8542;
  --frame-line: #c6a567;
  --frame-soft: #e3d3ae;
  isolation: isolate;
  border-color: #bda066;
  background: radial-gradient(ellipse 100% 32% at 20% 0%, #ead8a233, transparent 80%),
              radial-gradient(ellipse 100% 48% at 100% 100%, #dcebe840, transparent 85%),
              var(--paper);
  box-shadow: 0 1px 0 #ffffffeb inset, 0 0 0 3px #c6a5670c,
              0 4px 10px #7661390b, 0 22px 42px -20px #354e3b42;
}
html.dark #preference .reading-float {
  --frame-gold: #d4b472;
  --frame-line: #a88c51;
  --frame-soft: #756441;
  border-color: #af9156;
  background: radial-gradient(ellipse 100% 32% at 20% 0%, #c0a15a12, transparent 80%),
              radial-gradient(ellipse 100% 48% at 100% 100%, #3e8e7020, transparent 85%),
              var(--paper);
  box-shadow: 0 1px 0 #e7d6a82b inset, 0 0 0 3px #c6a56709,
              0 5px 12px #010a0830, 0 24px 48px -20px #010a0880;
}
#preference .reading-float::before {
  content: '';
  position: absolute;
  inset: 7px;
  border: 1px solid var(--frame-soft);
  border-radius: 10px;
  pointer-events: none;
  z-index: -1;
}
#preference .book-frame {
  position: absolute;
  inset: 0;
  z-index: 0;
  pointer-events: none;
  color: var(--frame-gold);
}
#preference .book-frame svg { width: 100%; height: 100%; overflow: visible; stroke: currentColor; stroke-width: .85; stroke-linecap: round; stroke-linejoin: round; }
#preference .frame-corner { position: absolute; width: 35px; height: 35px; }
#preference .corner-tl { left: 5px; top: 5px; }
#preference .corner-tr { right: 5px; top: 5px; transform: rotate(90deg); }
#preference .corner-br { right: 5px; bottom: 5px; transform: rotate(180deg); }
#preference .corner-bl { left: 5px; bottom: 5px; transform: rotate(270deg); }
#preference .frame-crest {
  position: absolute;
  width: 100px;
  height: 18px;
  top: 10px;
  left: calc(50% - 50px);
  background: none;
}
#preference .frame-crest svg { stroke-width: 1; }
#preference .frame-base {
  position: absolute;
  width: 70px;
  height: 14px;
  bottom: 7px;
  left: calc(50% - 35px);
  background: none;
}
#preference .reading-float .preview-toolbar { padding-top: 24px; }
#preference .reading-float .paper-list strong { display: inline-flex; align-items: center; gap: 8px; }
#preference .reading-float .paper-list strong::before {
  content: '';
  flex-shrink: 0;
  width: 5px;
  height: 5px;
  background: var(--frame-gold);
  transform: rotate(45deg);
  opacity: .8;
}
#preference .reading-float > .preview-toolbar,
#preference .reading-float > .paper,
#preference .reading-float > .preview-bottom { position: relative; z-index: 1; }
#preference .reading-float .preview-toolbar { color: var(--frame-gold); }
#preference .reading-float .preview-toolbar output { color: var(--muted); }
#preference .reading-float .preview-bottom { border-top-color: var(--frame-soft); }
@media(max-width:1180px) {
  #preference .frame-corner { width: 29px; height: 29px; }
  #preference .reading-float::before { inset: 6px; border-radius: 8px; }
  #preference .frame-crest { width: 84px; left: calc(50% - 42px); }
}
@media(forced-colors:active) {
  #preference .book-frame { display: none; }
  #preference .reading-float { background: Canvas; border-color: CanvasText; box-shadow: none; }
}
'''
once('</style>','\n'+CSS+'\n</style>')
source=source.replace('V5 设计预览','V6 设计预览').replace('>设计预览 V5</span>','>设计预览 V6</span>')
(HERE/'index.html').write_text(source)
print(json.dumps({'file':str(HERE/'index.html'),'bytes':len(source.encode()),'scope':'reading-preview ornament only'},ensure_ascii=False))
