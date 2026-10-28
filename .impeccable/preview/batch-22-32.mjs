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
const routes = { assistant: '/subjects/3/assistant', random: '/subjects/3/practice', wrong: '/subjects/3/wrong-book', records: '/subjects/3/records', dashboard: '/admin/dashboard', questions: '/admin/questions', categories: '/admin/categories', sets: '/admin/question-sets', users: '/admin/users', forbidden: '/403', missing: '/__missing-page' }
let adminSets = sets.map(s => ({ ...s, subjectId: 3, subjectName: subject.name }))
let adminQuestions = questions.map(q => ({ ...q, referenceAnswer: q.type === 'ESSAY' ? q.answer : null, categoryId: 11, categoryName: '网络协议', favorite: false, status: 1, createdAt: '2026-10-27 09:00:00', updatedAt: '2026-10-27 09:00:00' }))
let categories = [{ id: 11, name: '计算机网络', parentId: null, sort: 1, questionCount: 20, children: [{ id: 12, name: '网络协议', parentId: 11, sort: 1, questionCount: 20, children: [] }] }]
let users = [{id:2,username:'student',nickname:'林同学',email:'student@example.test',role:'ROLE_USER',status:1,answeredCount:128,createdAt:'2026-10-21 09:00:00'}, {id:3,username:'reviewer',nickname:'李同学',email:null,role:'ROLE_USER',status:1,answeredCount:72,createdAt:'2026-10-20 09:00:00'}]
let sessions = [{id:31,title:'网络层与传输层',createdAt:'2026-10-27 09:00:00',updatedAt:'2026-10-28 09:00:00'}]
async function body(request) { let raw=''; for await (const chunk of request) raw += chunk; return JSON.parse(raw || '{}') }
const extra = async (request,response,url) => {
 const p=url.pathname, method=request.method
 if (p==='/api/categories' && method==='GET') { json(response,categories);return true }
 if (p==='/api/admin/question-sets' && method==='GET') { json(response,adminSets);return true }
 let match=p.match(/^\/api\/admin\/question-sets\/(\d+)$/)
 if(match) { const id=Number(match[1]); if(method==='PUT'){const data=await body(request);adminSets=adminSets.map(s=>s.taskId===id?{...s,name:data.name}:s)}else if(method==='DELETE')adminSets=adminSets.filter(s=>s.taskId!==id);json(response,null);return true }
 if (p==='/api/admin/questions/export') {response.writeHead(200,{'Content-Type':'application/octet-stream','Content-Disposition':'attachment; filename=sample-questions.xlsx'});response.end('isolated preview export');return true}
 if (p==='/api/admin/questions/import') {for await(const chunk of request){};json(response,{successCount:2,failCount:1,errors:[{row:4,message:'示例：答案为空'}]});return true}
 if (p==='/api/admin/questions') {
  if(method==='GET'){let rows=adminQuestions.filter(q=>(!url.searchParams.get('keyword')||q.content.includes(url.searchParams.get('keyword')))&&(!url.searchParams.get('type')||q.type===url.searchParams.get('type'))&&(!url.searchParams.has('status')||q.status===Number(url.searchParams.get('status'))));const size=Number(url.searchParams.get('size')||10),page=Number(url.searchParams.get('page')||1);json(response,{records:rows.slice((page-1)*size,page*size),total:rows.length})}
  else {const data=await body(request);adminQuestions.push({...data,id:2001,categoryName:'网络协议',updatedAt:'2026-10-28 09:00:00'});json(response,{id:2001})}return true
 }
 match=p.match(/^\/api\/admin\/questions\/(\d+)$/)
 if(match){const id=Number(match[1]);if(method==='GET')json(response,adminQuestions.find(q=>q.id===id));else{if(method==='PUT'){const data=await body(request);adminQuestions=adminQuestions.map(q=>q.id===id?{...q,...data}:q)}else adminQuestions=adminQuestions.filter(q=>q.id!==id);json(response,null)}return true}
 if (p==='/api/admin/categories' && method==='POST'){const data=await body(request);const item={...data,id:41,questionCount:0,children:[],parentId:data.parentId??null};if(data.parentId)categories[0].children.push(item);else categories.push(item);json(response,{id:41});return true}
 match=p.match(/^\/api\/admin\/categories\/(\d+)$/)
 if(match){const id=Number(match[1]);if(method==='PUT'){const data=await body(request);for(const c of categories){if(c.id===id)Object.assign(c,data);for(const child of c.children)if(child.id===id)Object.assign(child,data)}}else categories=categories.filter(c=>c.id!==id).map(c=>({...c,children:c.children.filter(x=>x.id!==id)}));json(response,null);return true}
 if(p==='/api/admin/users'){const rows=users.filter(u=>!url.searchParams.get('keyword')||u.username.includes(url.searchParams.get('keyword')));json(response,{records:rows,total:rows.length});return true}
 match=p.match(/^\/api\/admin\/users\/(\d+)\/(role|status|password-reset)$/)
 if(match){if(match[2]==='password-reset')json(response,{newPassword:'Preview-Only-Password-2026!'});else{const data=await body(request);Object.assign(users.find(u=>u.id===Number(match[1])),data);json(response,null)}return true}
 if(p==='/api/admin/stats/overview'){json(response,{userCount:128,questionCount:260,todayActiveUsers:18,todayAnswerCount:92,totalAnswerCount:1824,accuracy:83.5});return true}
 if(p==='/api/admin/stats/trend'){json(response,{dates:Array.from({length:30},(_,i)=>`10-${String(i+1).padStart(2,'0')}`),registrations:Array.from({length:30},(_,i)=>2+i%5),answers:Array.from({length:30},(_,i)=>20+i*2)});return true}
 if(p==='/api/admin/stats/top-wrong'){json(response,adminQuestions.slice(0,5).map((q,i)=>({questionId:q.id,content:q.content,type:q.type,categoryName:q.categoryName,wrongCount:23-i*3,wrongRate:35-i*2})));return true}
 if(p==='/api/study/wrong-questions/sets'){json(response,sets.slice(0,4).map((s,i)=>({taskId:s.taskId,name:s.name,wrongCount:8+i,lastWrongAt:'2026-10-27 09:00:00'})));return true}
 if(p==='/api/study/records/sets'){json(response,sets.slice(0,4).map((s,i)=>({taskId:s.taskId,name:s.name,recordCount:20+i*2,correctCount:16+i,lastAt:'2026-10-27 09:00:00'})));return true}
 if(p==='/api/subjects/3/assistant/sessions'){json(response,sessions);return true}
 match=p.match(/^\/api\/subjects\/3\/assistant\/sessions\/(\d+)(\/messages)?$/)
 if(match){if(match[2])json(response,[{id:1,question:'网络层和传输层有什么区别？',answer:'网络层负责路由和转发，传输层负责端到端通信。',sources:[{sourceType:'BLOCK',sourceId:1,resourceId:201,title:'网络分层与协议基础',text:'网络层负责路由',score:0.9}],createdAt:'2026-10-27 09:00:00'}]);else if(method==='PUT'){const data=await body(request);sessions=sessions.map(s=>s.id===Number(match[1])?{...s,title:data.title}:s);json(response,null)}else{sessions=sessions.filter(s=>s.id!==Number(match[1]));json(response,null)}return true}
 if(p==='/api/subjects/3/assistant/ask'){await body(request);response.writeHead(200,{'Content-Type':'text/event-stream'});response.write('event: session\ndata: {"id":31}\n\nevent: sources\ndata: [{"sourceType":"BLOCK","sourceId":1,"resourceId":201,"title":"网络分层与协议基础","text":"网络层负责路由","score":0.9}]\n\n');setTimeout(()=>{response.end('event: delta\ndata:网络层负责路由与转发，传输层负责端到端通信。\n\nevent: done\ndata:\n\n')},500);return true}
 if(p==='/api/assistant/attachments'){for await(const chunk of request){};json(response,{id:991,url:'/api/files/991',name:'notes.txt',kind:'document',size:24});return true}
 return false
}
function entry(url) {
  const screen = url.searchParams.get('screen')
  const seed = routes[screen] ? `<script>sessionStorage.setItem('ea_access_token',${JSON.stringify(token)});sessionStorage.setItem('ea_user',${JSON.stringify(JSON.stringify(user))});sessionStorage.removeItem('ea_practice_session');localStorage.setItem('ea_theme','light');location.replace(${JSON.stringify(routes[screen])});</script>` : ''
  return `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>22–32 页预览</title><style>body{font:16px/1.8 sans-serif;background:#f6f8f7;color:#15211f;max-width:640px;margin:8vh auto;padding:32px}a{display:block;padding:18px 22px;margin:12px 0;border:1px solid #d1ddda;border-radius:8px;color:#19685f;text-decoration:none;background:white}a:focus-visible{outline:2px solid #19685f;outline-offset:4px}</style><body><nav aria-label="本批页面预览">${Object.keys(routes).map(name => `<a href="?screen=${name}">${({ assistant:'AI 助教',random:'随机练习',wrong:'学科错题',records:'学科记录',dashboard:'管理数据看板',questions:'题目管理',categories:'分类管理',sets:'套题管理',users:'用户管理',forbidden:'无权访问',missing:'页面不存在' })[name]}</a>`).join('')}</nav>${seed}</body></html>`
}
function json(response, data, code = 200, status = 200) { response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' }); response.end(JSON.stringify({ code, message: code === 200 ? 'ok' : '预览请求失败', data })) }
const preview = { name: 'local-ui-review-22-32', configureServer(server) {
  server.middlewares.use(async (request, response, next) => {
    const url = new URL(request.url, 'http://localhost'), p = url.pathname
    if (p === '/__ui-preview') { response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }); response.end(entry(url)); return }
    if (!p.startsWith('/api/')) return next()
    if (request.headers.authorization !== `Bearer ${token}`) return json(response, null, 40100, 401)
    if (await extra(request,response,url)) return
    if (p === '/api/users/me') return json(response, user)
    if (p === '/api/subjects/3') return json(response, subject)
    if (p === '/api/subjects') return json(response, [subject])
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
const server = await createServer({ root: frontend, configFile: path.join(frontend, 'vite.config.ts'), plugins: [preview], server: { host: '127.0.0.1', port: 5185, strictPort: true } })
await server.listen()
console.log('UI preview: http://127.0.0.1:5185/__ui-preview')
