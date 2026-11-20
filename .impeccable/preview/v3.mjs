// Isolated loopback fixtures; no requests reach a business server.
import { fileURLToPath, pathToFileURL } from 'node:url'
import path from 'node:path'
const root = fileURLToPath(new URL('../../', import.meta.url))
const frontend = path.join(root, 'frontend')
const { createServer } = await import(pathToFileURL(path.join(frontend, 'node_modules/vite/dist/node/index.js')).href)
const token = 'ui-review-only'
const user = { id: 90001, username: 'ui-review', nickname: '李翰', role: 'ROLE_ADMIN', email: 'review@example.test', bio: '记录每天的学习与进步。', createdAt: '2025-09-01T09:00:00', phone: null, emailVerified: true, phoneVerified: false, avatar: null, mustChangePassword: false }
const subject = { id: 3, name: '计算机网络与信息安全', description: '网络协议、密码学与安全实践', status: 1, questionCount: 20, resourceCount: 6, questionSetCount: 13, sort: 1, createdAt:'2026-09-01', updatedAt:'2026-10-29' }
const questions = Array.from({ length: 20 }, (_, i) => ({
  id: 1001 + i, type: ['SINGLE', 'MULTIPLE', 'JUDGE', 'ESSAY'][i % 4],
  content: ['网络层的主要功能是什么？', '以下哪些属于对称加密算法？', '数字签名可以验证消息来源和完整性。', '说明对称加密与非对称加密的区别，并各举一例。'][i % 4],
  options: i % 4 === 0 ? [{ label: 'A', content: '实现不同网络之间的路由与转发' }, { label: 'B', content: '提供可靠的端到端传输' }] : i % 4 === 1 ? [{ label: 'A', content: 'AES' }, { label: 'B', content: 'RSA' }, { label: 'C', content: 'DES' }] : [],
  answer: i % 4 === 3 ? '对称加密使用相同密钥，非对称加密使用配对的公钥和私钥。' : i % 4 === 2 ? 'T' : i % 4 === 1 ? 'A,C' : 'A', analysis: i % 4 === 0 ? '网络层负责在不同网络之间选择路径并转发数据包。' : '结合算法的密钥使用方式与安全目标进行判断。', difficulty: 3, knowledge_points: ['网络分层', '信息安全'],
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
const routes = { profile:'/settings/profile', overview:'/study/dashboard', subjects:'/subjects', resources:'/subjects/3/resources', bank:'/subjects/3/questions', answers:'/practice', random:'/subjects/3/practice', practice:'/practice', result:'/practice/result', review:'/study/review', favorites:'/study/favorites', wrongBook:'/study/wrong-book', wrongDetail:'/study/wrong-book/set/8?name=网络协议', wrong:'/subjects/3/wrong-book', studyRecords:'/study/records', records:'/subjects/3/records', recordDetail:'/study/records/set/8?name=网络协议', resource:'/subjects/3/resources/201', assistant:'/subjects/3/assistant', upload:'/import/upload', uploadHistory:'/import/upload', preview:'/import/21/preview', preference:'/settings/preference', security:'/settings/security', sets:'/admin/question-sets', dashboard:'/admin/dashboard', questions:'/admin/questions', categories:'/admin/categories', users:'/admin/users', forbidden:'/403', missing:'/__missing-page', set:'/subjects/3/sets/8?name=网络协议与分层模型' }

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
  if (!routes[screen]) return '<!doctype html><html lang="zh-CN"><title>V3 本地示例</title><body>'+Object.keys(routes).map(name=>`<p><a href="?screen=${name}">${name}</a></p>`).join('')+'</body></html>'
  const review = screen === 'answers', finished = screen === 'result'
  const session = {title:'网络协议与分层模型', questions:questions.map(q=>({...q,categoryId:11,categoryName:subject.name,referenceAnswer:q.type==='ESSAY'?q.answer:null,favorite:false,...(!review&&!finished?{answer:null,referenceAnswer:null,analysis:null}:{})})),answers:questions.map((q,i)=>({userAnswer:review||finished?q.answer:'',submitted:finished&&i<18,correct:finished&&i<15?i<12:null,recordId:finished&&i<18?i+1:null,answer:review||finished?q.answer:null,referenceAnswer:review||finished?q.answer:null,analysis:review||finished?q.analysis:null,marked:false,selfGraded:false})),currentIndex:0,elapsedSeconds:finished?754:0,finished,mode:review?'ANSWER_REVIEW':'PRACTICE',source:{setId:8,subjectId:3}}
  const seed = `<script>sessionStorage.setItem('ea_access_token',${JSON.stringify(token)});sessionStorage.setItem('ea_user',${JSON.stringify(JSON.stringify(user))});sessionStorage.setItem('ea_practice_session',${JSON.stringify(JSON.stringify(session))});localStorage.setItem('ea_theme',${JSON.stringify(url.searchParams.get('theme')==='dark'?'dark':'light')});localStorage.setItem('ea_font_scale','m');location.replace(${JSON.stringify(routes[screen])});</script>`
  return '<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>V3 本地示例</title><body>'+seed+'</body></html>'
}
function json(response, data, code = 200, status = 200) { response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' }); response.end(JSON.stringify({ code, message: code === 200 ? 'ok' : '预览请求失败', data })) }

const historyRows = Array.from({length:14},(_,i)=>({id:i+1,ownerUserId:user.id,requestId:'fixture-'+i,fileName:`网络学习资料 ${i+1}.pdf`,sizeBytes:2048,importType:i%2?'LEARNING_RESOURCE':'QUESTION_BANK',subjectId:3,subjectName:subject.name,categoryId:11,status:i===0?'FAILED':i%2?'PUBLISHED':'REVIEWING',phase:'DONE',taskId:21,canPreview:i!==0,errorMessage:i===0?'示例：文档加密，无法读取正文':null,failureStage:i===0?'PARSE':null,createdAt:'2026-10-29T09:00:00',updatedAt:'2026-10-29T09:01:00'}))
const fullQuestions = () => questions.map(q=>({...q,referenceAnswer:q.type==='ESSAY'?q.answer:null,categoryId:11,categoryName:subject.name,favorite:false,knowledgePoints:q.knowledge_points}))
let favorites = fullQuestions().slice(0,8).map((q,i)=>({...q,id:i+1,questionId:q.id,createdAt:'2026-10-29T09:00:00'}))
const recordsData = fullQuestions().slice(0,8).map((q,i)=>({...q,id:i+1,questionId:q.id,correct:i%3===0?false:i%3===1?true:null,userAnswer:q.answer,timeSpent:30+i*5,createdAt:'2026-10-29T09:00:00',wrongCount:i+1,resolved:0,lastWrongAt:'2026-10-29T09:00:00'}))
function pageData(rows,url) { const page=Number(url.searchParams.get('page')||1),size=Number(url.searchParams.get('size')||10);return {records:rows.slice((page-1)*size,page*size),total:rows.length,page,size} }
async function v3Extra(request,response,url) {
 const p=url.pathname,method=request.method
 if(p==='/api/users/me'){if(method==='PUT')Object.assign(user,await body(request));json(response,user);return true}
 if(p==='/api/users/me/login-logs'){json(response,[{id:1,ip:'192.0.2.24',userAgent:'Mozilla/5.0 Chrome/130.0 Windows NT 10.0',createdAt:'2026-10-29T09:00:00'}]);return true}
 if(p==='/api/study/stats'){json(response,{totalAnswered:128,totalCorrect:108,accuracy:84.4,todayAnswered:12,streakDays:7,favoriteCount:favorites.length,wrongCount:20,daily:Array.from({length:91},(_,i)=>{const d=new Date();d.setDate(d.getDate()-(90-i));return {date:`${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`,count:i%7*3,correct:i%7*2}})});return true}
 if(p==='/api/study/favorites'){json(response,pageData(favorites,url));return true}
 if(/^\/api\/study\/favorites\/\d+$/.test(p)){if(method==='DELETE')favorites=favorites.filter(q=>q.questionId!==Number(p.split('/').at(-1)));json(response,null);return true}
 if(p==='/api/study/records'||p==='/api/study/wrong-questions'){json(response,pageData(recordsData,url));return true}
 if(/^\/api\/study\/wrong-questions\/\d+$/.test(p)){json(response,null);return true}
 if(p==='/api/review/today'){json(response,fullQuestions().slice(0,4).map(q=>({cardId:q.id,question:{...q,answer:null,referenceAnswer:null,analysis:null}})));return true}
 if(p==='/api/review/upcoming'){json(response,Array.from({length:7},(_,i)=>({date:`2026-10-${30+i}`,count:i+2})));return true}
 if(/^\/api\/review\/\d+\/grade$/.test(p)){json(response,null);return true}
 if(/^\/api\/questions\/\d+$/.test(p)){json(response,fullQuestions().find(q=>q.id===Number(p.split('/').at(-1))));return true}
 if(/^\/api\/questions\/\d+\/submit$/.test(p)){const answer=await body(request),q=fullQuestions().find(q=>q.id===Number(p.split('/')[3]));json(response,{recordId:q.id+10000,correct:q.type==='ESSAY'?null:answer.userAnswer===q.answer,userAnswer:answer.userAnswer,answer:q.answer,referenceAnswer:q.referenceAnswer,analysis:q.analysis});return true}
 if(p==='/api/practice/random'){json(response,fullQuestions().slice(0,Number(url.searchParams.get('count')||10)).map(q=>({...q,answer:null,referenceAnswer:null,analysis:null})));return true}
 if(p==='/api/import-uploads'){
  if(method==='POST'){const data=await body(request),row={...historyRows[1],...data,id:200,status:'UPLOADING',phase:'UPLOADING',taskId:null,canPreview:false};historyRows.unshift(row);json(response,row);return true}
  const found=historyRows.filter(row=>(!url.searchParams.get('keyword')||row.fileName.includes(url.searchParams.get('keyword')))&&(!url.searchParams.get('group')||url.searchParams.get('group')==='ALL'||(url.searchParams.get('group')==='FAILED'?row.status==='FAILED':row.status!=='FAILED')));json(response,pageData(found,url));return true
 }
 if(/^\/api\/import-uploads\/\d+\/file$/.test(p)){for await(const chunk of request){};const row=historyRows.find(x=>x.id===Number(p.split('/')[3]));Object.assign(row,{status:'REVIEWING',phase:'DONE',taskId:21,canPreview:true});json(response,row);return true}
 if(/^\/api\/import-uploads\/\d+$/.test(p)){json(response,historyRows.find(x=>x.id===Number(p.split('/')[3])));return true}
 if(p==='/api/import-tasks/21/preview'){json(response,{id:21,ownerUserId:user.id,fileName:'计算机网络与信息安全习题.pdf',importType:'QUESTION_BANK',subjectId:3,status:'REVIEWING',version:1,canEdit:true,canPublish:true,legacyFrozen:false,aiResult:JSON.stringify({subject:subject.name,chapters:[{name:'网络协议基础',knowledge_points:['网络分层'],questions:questions.slice(0,4)}]})});return true}
 return false
}
const preview = { name: 'local-ui-review-22-32', configureServer(server) {
  server.middlewares.use(async (request, response, next) => {
    const url = new URL(request.url, 'http://localhost'), p = url.pathname
    if (p === '/__ui-preview') { response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }); response.end(entry(url)); return }
    if (!p.startsWith('/api/')) return next()
    if (request.headers.authorization !== `Bearer ${token}`) return json(response, null, 40100, 401)
    if (await v3Extra(request,response,url)) return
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
const server = await createServer({ root: frontend, configFile: path.join(frontend, 'vite.config.ts'), plugins: [preview], server: { host: '127.0.0.1', port: 5189, strictPort: true } })
await server.listen()
console.log('UI preview: http://127.0.0.1:5189/__ui-preview')
