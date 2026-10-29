// Isolated loopback fixtures; no requests reach a business server.
import { fileURLToPath, pathToFileURL } from 'node:url'
import path from 'node:path'
const root = fileURLToPath(new URL('../../', import.meta.url))
const frontend = path.join(root, 'frontend')
const { createServer } = await import(pathToFileURL(path.join(frontend, 'node_modules/vite/dist/node/index.js')).href)
const token = 'ui-review-only'
const user = { id: 90001, username: 'ui-review', nickname: '李翰', role: 'ROLE_ADMIN', email: 'review@example.test' }
const subject = { id: 3, name: '计算机网络与信息安全', description: '网络协议、密码学与安全实践', status: 1, questionCount: 260, questionSetCount: 13, resourceCount: 6 }
const questions = Array.from({ length: 20 }, (_, i) => ({
  id: 1001 + i, type: ['SINGLE', 'MULTIPLE', 'JUDGE', 'ESSAY'][i % 4],
  content: ['网络层的主要功能是什么？', '以下哪些属于对称加密算法？', '数字签名可以验证消息来源和完整性。', '说明对称加密与非对称加密的区别，并各举一例。'][i % 4],
  options: i % 4 === 0 ? [{ label: 'A', content: '实现不同网络之间的路由与转发' }, { label: 'B', content: '提供可靠的端到端传输' }] : i % 4 === 1 ? [{ label: 'A', content: 'AES' }, { label: 'B', content: 'RSA' }, { label: 'C', content: 'DES' }] : [],
  answer: i % 4 === 3 ? '对称加密使用相同密钥，非对称加密使用配对的公钥和私钥。' : i % 4 === 2 ? 'T' : i % 4 === 1 ? 'A,C' : 'A', analysis: '结合协议层次与密钥关系进行判断。', difficulty: 3, knowledge_points: ['网络分层', '信息安全'],
}))
const resourceNames = ['网络分层与协议基础', '密码学核心概念与应用', '传输层：从连接管理到拥塞控制', '数字签名与身份认证', '网络安全实验指南', '期末复习：知识体系与典型案例']
const resources = resourceNames.map((title, i) => ({
  id: 201 + i, subjectId: 3, title, summary: '从典型场景出发，梳理关键概念、工作原理和实际应用，结合示例掌握分析方法。',
  createdAt: '2026-10-27 09:00:00', updatedAt: '2026-10-27 09:00:00', status: 'PUBLISHED', canEdit: true, canDownloadSource: false,
  blocks: Array.from({ length: 3 + i }, (_, n) => ({ id: i * 10 + n, resourceId: 201 + i, title: `核心概念 ${n + 1}`, summary: '通过案例理解协议行为与安全机制。', keyPoints: ['分层设计', '协议协作'], examples: ['跨网络通信'], sort: n })),
}))
const sets = Array.from({ length: 13 }, (_, i) => ({ taskId: 8 + i, name: ['网络协议与分层模型', '现代密码学与网络安全综合练习', '传输层与拥塞控制专项练习'][i % 3] + (i > 2 ? ` · 第 ${i + 1} 套` : ''), questionCount: questions.length, createdAt: '2026-10-27 09:00:00' }))
resources[0].sourceStoredFileId = 990
resources[0].canDownloadSource = true
resources[0].blocks.forEach((b, i) => { b.pageRange = `${i * 4 + 1}–${i * 4 + 4}`; b.examples = ['浏览器访问网站时，数据经过应用层、传输层、网络层和数据链路层。', '比较同一请求在不同协议层中的数据形态。'] })
resources[1].canEdit = false
const routes = { catalog: '/subjects', subject: '/subjects/3/resources', practice: '/practice', answers: '/practice', resource: '/subjects/3/resources/201', questions: '/subjects/3/questions', set: '/subjects/3/sets/8?name=' + encodeURIComponent(sets[0].name), readonly: '/subjects/3/resources/202' }
function practiceSession(review) {
  return { title: '网络协议与分层模型', mode: review ? 'ANSWER_REVIEW' : 'PRACTICE', source: { setId: 8, subjectId: 3 }, currentIndex: 0, elapsedSeconds: 0, finished: false,
    questions: questions.map(q=>({...q,categoryId:11,categoryName:subject.name,favorite:false,referenceAnswer:q.type==='ESSAY'?q.answer:null,...(review?{}:{answer:null,referenceAnswer:null,analysis:null})})),
    answers: questions.map((q,index)=>({userAnswer:review?(q.type==='ESSAY'?'':q.answer):index===1?'A':'',submitted:false,correct:null,recordId:null,answer:review?q.answer:null,referenceAnswer:review&&q.type==='ESSAY'?q.answer:null,analysis:review?q.analysis:null,marked:!review&&index===2,selfGraded:false})) }
}
function entry(url) {
  const screen = url.searchParams.get('screen')
  const seed = routes[screen] ? `<script>sessionStorage.setItem('ea_access_token',${JSON.stringify(token)});sessionStorage.setItem('ea_user',${JSON.stringify(JSON.stringify(user))});sessionStorage.removeItem('ea_practice_session');${['practice','answers'].includes(screen) ? `sessionStorage.setItem('ea_practice_session',${JSON.stringify(JSON.stringify(practiceSession(screen === 'answers')))});` : ''}localStorage.setItem('ea_theme',${JSON.stringify(url.searchParams.get('theme') === 'dark' ? 'dark' : 'light')});location.replace(${JSON.stringify(routes[screen])});</script>` : ''
  const names = { catalog: '学科中心', subject: '学科内返回', practice: '练习标记', answers: '查看答案退出', resource: '学习资源详情', questions: '学科题库', set: '套题详情', readonly: '只读资源详情' }
  return `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>19–21 页预览</title><style>body{font:16px/1.8 sans-serif;background:#f6f8f7;color:#15211f;max-width:640px;margin:8vh auto;padding:32px}a{display:block;padding:18px 22px;margin:12px 0;border:1px solid #d1ddda;border-radius:8px;color:#19685f;text-decoration:none;background:white}a:focus-visible{outline:2px solid #19685f;outline-offset:4px}</style><body><nav aria-label="本批页面预览">${Object.keys(routes).map(name => `<a href="?screen=${name}">${names[name]}</a>`).join('')}</nav>${seed}</body></html>`
}
function json(response, data, code = 200, status = 200) { response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' }); response.end(JSON.stringify({ code, message: code === 200 ? 'ok' : '预览请求失败', data })) }
const preview = { name: 'local-navigation-feedback', configureServer(server) {
  server.middlewares.use(async (request, response, next) => {
    const url = new URL(request.url, 'http://localhost'), p = url.pathname
    if (p === '/__ui-preview') { response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }); response.end(entry(url)); return }
    if (!p.startsWith('/api/')) return next()
    if (request.headers.authorization !== `Bearer ${token}`) return json(response, null, 40100, 401)
    if (p === '/api/users/me') return json(response, user)
    if (p === '/api/subjects/3') return json(response, subject)
    if (p === '/api/subjects') return json(response, [subject,{...subject,id:4,name:'高等数学',questionCount:0,questionSetCount:0,resourceCount:0},{...subject,id:5,name:'数据科学与超长学科名称统计校验',questionCount:38420,questionSetCount:1280,resourceCount:120}])
    if (p === '/api/subjects/3/question-sets') return json(response, sets)
    if (p === '/api/resources') return json(response, resources)
    if (/^\/api\/question-sets\/\d+\/questions$/.test(p)) return json(response, questions.map(q => ({ ...q, referenceAnswer: q.type === 'ESSAY' ? q.answer : null, categoryId: 11, categoryName: subject.name, favorite: false, ...(url.searchParams.get('mode') === 'practice' ? { answer: null, referenceAnswer: null, analysis: null } : {}) })))
    if (/^\/api\/question-sets\/\d+\/question-type-counts$/.test(p)) return json(response, ['SINGLE','MULTIPLE','JUDGE','ESSAY'].map(type => ({type,count:questions.filter(q=>q.type===type).length})))
    if (/^\/api\/resources\/20[1-6]$/.test(p)) {
      const resource = resources.find(r => r.id === Number(p.split('/').at(-1)))
      if (request.method === 'GET') return json(response, resource)
      if (request.method === 'PUT' && resource.canEdit) { let raw = ''; for await (const chunk of request) raw += chunk; const data = JSON.parse(raw); Object.assign(resource, {title:data.title,summary:data.summary ?? ''}); return json(response, resource) }
    }
    if (p === '/api/files/990/download' && request.method === 'GET') { response.writeHead(200, {'Content-Type':'text/plain; charset=utf-8','Content-Disposition':"attachment; filename*=UTF-8''network-notes.txt"}); response.end('本机示例：网络分层与协议基础'); return }
    if (/^\/api\/questions\/\d+\/ai-explanation\/stream$/.test(p) && request.method === 'POST') { response.writeHead(200, {'Content-Type':'text/event-stream'}); response.end('event: cached\ndata:### 协议分层\n\nevent: delta\ndata:网络层负责路由与转发，传输层负责端到端通信。\n\nevent: done\ndata:\n\n'); return }
    return json(response, null, 40400, 404)
  })
} }
const server = await createServer({ root: frontend, configFile: path.join(frontend, 'vite.config.ts'), plugins: [preview], server: { host: '127.0.0.1', port: 5188, strictPort: true } })
await server.listen()
console.log('UI preview: http://127.0.0.1:5188/__ui-preview')
