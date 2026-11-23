import { masteryLabels, type StudyAssessment } from '@/utils/studyAssessment'

const escapeHtml = (value: string) => value.replace(/[&<>"']/g, character => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[character]!)
const rateText = (value: number | null) => value === null ? '待自评' : `${value}%`

export function studyAssessmentHtml(report: StudyAssessment): string {
  const scope = report.scope.keyword ? `${report.scope.subjectName} · 套题搜索：${report.scope.keyword}` : `${report.scope.subjectName} · 全部套题及散题`
  const rows = report.knowledge.map(item => `<tr data-category-id="${item.categoryId}"><th scope="row">${escapeHtml(item.name)}</th><td>${item.graded} / ${item.questions} 题${item.pending ? `<small>待自评 ${item.pending} 题</small>` : ''}</td><td>${item.correct} 题</td><td><strong>${rateText(item.accuracy)}</strong><span class="bar" aria-hidden="true"><i style="width:${item.accuracy ?? 0}%"></i></span></td><td><span class="level ${item.level}">${masteryLabels[item.level]}</span></td></tr>`).join('')
  const directions = report.knowledge.map(item => `<li data-category-id="${item.categoryId}"><h3>${escapeHtml(item.name)}<span>${masteryLabels[item.level]}</span></h3><p>${escapeHtml(item.direction)}</p></li>`).join('')
  const timeZone = Intl.DateTimeFormat().resolvedOptions().timeZone
  return `<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
<title>学习评估报告 · ${escapeHtml(report.scope.subjectName)}</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#edf3f1;color:#183c35;font-family:"Noto Sans SC","Microsoft YaHei",sans-serif;font-size:14px;line-height:1.8}.report{max-width:960px;margin:32px auto;padding:42px 48px;background:#fff;border:1px solid #e4e4e7;border-radius:10px}header{border-bottom:2px solid #09090b;padding-bottom:22px;margin-bottom:26px}.brand{font-size:14px;font-weight:700;color:#09090b}h1{margin:12px 0 16px;font:700 32px/1.5 "Noto Serif SC","Songti SC",serif}h2{font-size:19px;margin:30px 0 16px}h3{font-size:14px;margin:0 0 8px}p{margin:6px 0;overflow-wrap:anywhere}.meta{display:grid;gap:5px;color:#63636e;font-size:12px}.actions{display:flex;justify-content:flex-end;max-width:960px;margin:24px auto -12px}button{border:1px solid #18181b;border-radius:8px;background:#18181b;color:#fafafa;padding:10px 18px;font:inherit;cursor:pointer}button:focus-visible{outline:3px solid #18181b;outline-offset:3px}.metrics{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:16px;padding:20px 0;border-bottom:1px solid #e4e4e7}.metrics dt{font-size:12px;color:#63636e}.metrics dd{margin:6px 0 0;font:600 28px/1.4 "Noto Serif SC","Songti SC",serif}.metrics small{font:12px sans-serif;color:#63636e}.context,.method{font-size:12px;color:#63636e}.context{margin-top:18px}.table-wrap{overflow-x:auto}table{border-collapse:collapse;width:100%;table-layout:fixed;font-size:13px}thead{display:table-header-group}th,td{padding:13px 10px;border-bottom:1px solid #e4e4e7;text-align:left;vertical-align:middle;overflow-wrap:anywhere}thead th{background:#f8f8fa;font-size:12px;font-weight:600}th:first-child{width:30%}tbody th{font-weight:500}td small{display:block;color:#63636e;font-size:11px}.bar{display:block;height:5px;background:#ececf0;border-radius:3px;margin-top:8px;overflow:hidden}.bar i{display:block;height:100%;background:#0d7a6e}.level{font-size:12px;font-weight:600}.level.improve{color:#b91c1c}.level.consolidate,.level.limited,.level.pending{color:#92400e}.level.strong{color:#0d7a6e}.directions{padding-left:22px}.directions li{padding:12px 0;border-bottom:1px solid #e4e4e7;break-inside:avoid}.directions h3 span{margin-left:14px;color:#526c64;font-size:12px;font-weight:400}.directions p{font-size:13px}.method{margin-top:24px;padding-top:18px;border-top:1px solid #d7e4df}.groups{font-size:12px;color:#526c64;overflow-wrap:anywhere}tr{break-inside:avoid}h2,h3{break-after:avoid}@media(max-width:1000px){.report{margin:20px;padding:28px}.actions{margin:20px 20px -4px}}@media print{@page{size:A4;margin:14mm}body{background:#fff;font-size:12px}.report{max-width:none;margin:0;padding:0;border:0;border-radius:0}.actions{display:none}.table-wrap{overflow:visible}.metrics dd{font-size:24px}h1{font-size:28px}h2{font-size:17px}.bar{print-color-adjust:exact}thead th{print-color-adjust:exact}}
</style></head><body>
<div class="actions"><button type="button" id="print-report">打印 / 保存为 PDF</button></div>
<main class="report"><header><div class="brand">精英学院</div><h1>学习评估报告</h1><div class="meta"><span>学习者：${escapeHtml(report.scope.owner)}</span><span>评估范围：${escapeHtml(scope)}</span><span>记录期间：${escapeHtml(report.from.replace('T', ' '))} — ${escapeHtml(report.to.replace('T', ' '))}</span><span>生成时间：${escapeHtml(report.generatedAt.toLocaleString('zh-CN', { hour12: false }))}（${escapeHtml(timeZone)}）</span></div></header>
<section aria-labelledby="overall-heading"><h2 id="overall-heading">作答概况</h2><dl class="metrics"><div data-metric="answered" data-value="${report.answered}"><dt>作答</dt><dd>${report.answered}<small> 次</small></dd></div><div data-metric="correct" data-value="${report.correct}"><dt>答对</dt><dd>${report.correct}<small> 次</small></dd></div><div data-metric="accuracy" data-value="${report.accuracy ?? ''}"><dt>正确率（已评作答）</dt><dd>${rateText(report.accuracy)}</dd></div><div data-metric="pending" data-value="${report.pending}"><dt>待自评</dt><dd>${report.pending}<small> 次</small></dd></div></dl><p class="context">已评 ${report.graded} 次，答错 ${report.wrong} 次；覆盖 ${report.uniqueQuestions} 道不同题目、${report.knowledge.length} 个题目分类。</p><p class="groups">套题范围：${report.groups.map(escapeHtml).join('、')}</p></section>
<section aria-labelledby="knowledge-heading"><h2 id="knowledge-heading">知识点掌握程度</h2><p class="context">按当前题目分类汇总，每题取最近一次作答，避免重复作答放大样本。</p><div class="table-wrap"><table><thead><tr><th scope="col">知识点 / 题目分类</th><th scope="col">已评 / 覆盖</th><th scope="col">答对</th><th scope="col">正确率</th><th scope="col">掌握情况</th></tr></thead><tbody>${rows}</tbody></table></div></section>
<section aria-labelledby="directions-heading"><h2 id="directions-heading">需要精进的方向</h2>${report.pending ? `<p class="context">先完成 ${report.pending} 次待自评作答的评价，使后续评估更完整。</p>` : ''}<ol class="directions">${directions}</ol></section>
<footer class="method"><p>统计口径：作答与答对统计范围内的全部历史记录；正确率 = 答对次数 ÷ 已评次数。待自评记录单列，不计入正确率分母。知识点评估使用每题最近一次作答，已评少于 5 道题时标为“样本较少”。</p><p>等级规则：已评至少 5 道题时，正确率 ≥85% 为“掌握较好”，60%–84.9% 为“继续巩固”，低于 60% 为“优先提升”；没有已评题时标为“待自评”。建议由本次记录按上述规则生成。</p></footer>
</main><script>document.getElementById('print-report').addEventListener('click',function(){window.print()});</script></body></html>`
}

export function saveStudyAssessment(report: StudyAssessment) {
  const date = report.generatedAt
  const stamp = `${date.getFullYear()}${String(date.getMonth() + 1).padStart(2, '0')}${String(date.getDate()).padStart(2, '0')}-${String(date.getHours()).padStart(2, '0')}${String(date.getMinutes()).padStart(2, '0')}`
  const name = report.scope.subjectName.replace(/[\\/:*?"<>|]/g, '_')
  const blob = new Blob([studyAssessmentHtml(report)], { type: 'text/html;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `学习评估-${name}-${stamp}.html`
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}
