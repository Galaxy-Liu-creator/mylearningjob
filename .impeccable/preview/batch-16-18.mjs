// Isolated loopback fixtures; no requests reach a business server.
import { fileURLToPath, pathToFileURL } from 'node:url'
import path from 'node:path'
const root = fileURLToPath(new URL('../../', import.meta.url))
const frontend = path.join(root, 'frontend')
const { createServer } = await import(pathToFileURL(path.join(frontend, 'node_modules/vite/dist/node/index.js')).href)
const token = 'ui-review-only'
const user = { id: 90001, username: 'ui-review', nickname: '李翰', role: 'ROLE_ADMIN', email: 'review@example.test' }
const subject = { id: 3, name: '计算机网络与信息安全', description: '网络协议、密码学与安全实践', status: 1, questionCount: 20, resourceCount: 6 }
const questions = Array.from({ length: 20 }, (_, i) => ({
  id: 1001 + i, type: ['SINGLE', 'MULTIPLE', 'JUDGE', 'ESSAY'][i % 4],
  content: ['网络层的主要功能是什么？', '以下哪些属于对称加密算法？', '数字签名可以验证消息来源和完整性。', '说明对称加密与非对称加密的区别，并各举一例。'][i % 4],
  options: [{ label: 'A', content: '实现不同网络之间的路由与转发' }, { label: 'B', content: '提供可靠的端到端传输' }],
  answer: i % 4 === 3 ? '使用相同密钥 / 使用配对的公钥和私钥。' : 'A', analysis: '结合协议层次与密钥关系进行判断。', difficulty: 3, knowledge_points: ['网络分层', '信息安全'],
}))
const screenNames = { result: '练习结果', preview: '导入预览 · 题库', blocks: '导入预览 · 学习资源', published: '已发布预览', resources: '学科学习资源' }
const resourceNames = ['网络分层与协议基础', '密码学核心概念与应用', '传输层：从连接管理到拥塞控制', '数字签名与身份认证', '网络安全实验指南', '期末复习：知识体系与典型案例']
const resources = resourceNames.map((title, i) => ({
  id: 201 + i, subjectId: 3, title, summary: '从典型场景出发，梳理关键概念、工作原理和实际应用，结合示例掌握分析方法。',
  createdAt: '2026-10-27 09:00:00', updatedAt: '2026-10-27 09:00:00', status: 'PUBLISHED', canEdit: true, canDownloadSource: false,
  blocks: Array.from({ length: 3 + i }, (_, n) => ({ id: i * 10 + n, resourceId: 201 + i, title: `核心概念 ${n + 1}`, summary: '通过案例理解协议行为与安全机制。', keyPoints: ['分层设计', '协议协作'], examples: ['跨网络通信'], sort: n })),
}))
const bank = { subject: subject.name, chapters: [
  { name: '网络协议基础', knowledge_points: ['网络分层', '路由转发'], questions: questions.slice(0, 4) },
  { name: '密码学与安全实践', knowledge_points: ['密码学'], questions: questions.slice(4, 8) },
] }
const resourceData = { subject: subject.name, title: '网络与安全学习笔记', blocks: resources[0].blocks.map(block => ({ title: block.title, summary: block.summary, key_points: block.keyPoints, examples: block.examples, page_range: '1–5' })) }
let tasks = new Map()
function reset() { tasks = new Map([21, 22, 23].map(id => [id, { id, ownerUserId: user.id, fileName: id === 22 ? '网络与安全学习笔记.pdf' : '计算机网络与信息安全综合习题.pdf', importType: id === 22 ? 'LEARNING_RESOURCE' : 'QUESTION_BANK', subjectId: 3, status: id === 23 ? 'PUBLISHED' : 'REVIEWING', version: 1, canEdit: id !== 23, canPublish: id !== 23, legacyFrozen: false, aiResult: JSON.stringify(id === 22 ? resourceData : bank) }])) }
reset()
function entry(url) {
  const screen = url.searchParams.get('screen')
  const routes = { result: '/practice/result', preview: '/import/21/preview', blocks: '/import/22/preview', published: '/import/23/preview', resources: '/subjects/3/resources' }
  const session = { title: '现代密码学与网络安全 · 综合练习', questions, answers: questions.map((q, i) => ({ userAnswer: i < 18 ? 'A' : '', submitted: i < 18, correct: i >= 15 ? null : i < 12, recordId: i < 18 ? i + 1 : null, answer: q.answer, referenceAnswer: q.answer, analysis: q.analysis, marked: false, selfGraded: false })), currentIndex: 0, elapsedSeconds: 754, finished: true, mode: 'PRACTICE', source: { setId: 8, subjectId: 3 } }
  const seed = routes[screen] ? `<script>sessionStorage.setItem('ea_access_token',${JSON.stringify(token)});sessionStorage.setItem('ea_user',${JSON.stringify(JSON.stringify(user))});sessionStorage.setItem('ea_practice_session',${JSON.stringify(JSON.stringify(session))});localStorage.setItem('ea_theme','light');location.replace(${JSON.stringify(routes[screen])});</script>` : ''
  return `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>16–18 页预览</title><style>body{font:16px/1.8 sans-serif;background:#f6f8f7;color:#15211f;max-width:640px;margin:8vh auto;padding:32px}a{display:block;padding:18px 22px;margin:12px 0;border:1px solid #d1ddda;border-radius:8px;color:#19685f;text-decoration:none;background:white}a:focus-visible{outline:2px solid #19685f;outline-offset:4px}</style><body><nav aria-label="本批页面预览">${Object.keys(routes).map(name => `<a href="?screen=${name}">${screenNames[name]}</a>`).join('')}</nav>${seed}</body></html>`
}
function json(response, data, code = 200, status = 200) { response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' }); response.end(JSON.stringify({ code, message: code === 200 ? 'ok' : '预览请求失败', data })) }
const preview = { name: 'local-ui-review-16-18', configureServer(server) {
  server.middlewares.use(async (request, response, next) => {
    const url = new URL(request.url, 'http://localhost'), p = url.pathname
    if (p === '/__ui-preview') { response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }); response.end(entry(url)); return }
    if (!p.startsWith('/api/')) return next()
    if (request.headers.authorization !== `Bearer ${token}`) return json(response, null, 40100, 401)
    if (p === '/api/users/me') return json(response, user)
    if (p === '/api/subjects/3') return json(response, subject)
    if (p === '/api/subjects') return json(response, [subject])
    if (p === '/api/resources') return json(response, resources)
    if (p === '/api/question-sets/8/questions') return json(response, questions)
    if (/^\/api\/resources\/20[1-6]$/.test(p)) return json(response, resources.find(r => r.id === Number(p.split('/').at(-1))))
    const match = p.match(/^\/api\/import-tasks\/(\d+)\/(preview|publish)$/)
    if (match) {
      const task = tasks.get(Number(match[1]))
      if (!task) return json(response, null, 40400, 404)
      if (request.method === 'GET' && match[2] === 'preview') return json(response, task)
      if (request.method === 'PATCH' && match[2] === 'preview') {
        let raw = ''; for await (const chunk of request) raw += chunk
        const data = JSON.parse(raw)
        if (data.version !== task.version) return json(response, null, 40900, 409)
        Object.assign(task, { aiResult: data.aiResult, version: task.version + 1 }); return json(response, task)
      }
      if (request.method === 'POST' && match[2] === 'publish' && task.canPublish) { Object.assign(task, { status: 'PUBLISHED', canEdit: false, canPublish: false }); return json(response, null) }
    }
    return json(response, null, 40400, 404)
  })
} }
const server = await createServer({ root: frontend, configFile: path.join(frontend, 'vite.config.ts'), plugins: [preview], server: { host: '127.0.0.1', port: 5183, strictPort: true } })
await server.listen()
console.log('UI preview: http://127.0.0.1:5183/__ui-preview')
