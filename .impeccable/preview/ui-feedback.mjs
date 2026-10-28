// Loopback-only synthetic APIs for the three user feedback screens.
import { fileURLToPath, pathToFileURL } from 'node:url'
import path from 'node:path'
const root = fileURLToPath(new URL('../../', import.meta.url)), frontend = path.join(root, 'frontend')
const { createServer } = await import(pathToFileURL(path.join(frontend, 'node_modules/vite/dist/node/index.js')).href)
const token = 'ui-feedback-only'
let user = {id:90001,username:'ui-review',nickname:'林同学',bio:'记录每天的学习与进步。',role:'ROLE_ADMIN',email:'review@example.test',createdAt:'2026-09-01T09:00:00'}
const routes = {dashboard:'/admin/dashboard',profile:'/settings/profile',upload:'/import/upload'}
const json=(r,data,status=200)=>{r.writeHead(status,{'Content-Type':'application/json; charset=utf-8'});r.end(JSON.stringify({code:status === 200 ? 200 : 50000,message:status === 200 ? 'ok' : '示例请求失败',data}))}
const read=async r=>{let text='';for await(const chunk of r)text+=chunk;return JSON.parse(text||'{}')}
const subject={id:3,name:'计算机网络',description:'网络协议与信息安全',status:1,questionCount:260}
let task={id:21,ownerUserId:90001,storedFileId:991,fileName:'示例资料.pdf',importType:'QUESTION_BANK',subjectId:3,status:'UPLOADED',version:1,canEdit:true,canPublish:true,legacyFrozen:false,createdAt:'2026-10-28T09:00:00',updatedAt:'2026-10-28T09:00:00',aiResult:'{"chapters":[]}'}
const preview = {name:'ui-feedback-fixtures',configureServer(server){server.middlewares.use(async(req,res,next)=>{
 const url=new URL(req.url,'http://localhost'),p=url.pathname
 if(p==='/__ui-preview'){
  const screen=url.searchParams.get('screen'),theme=url.searchParams.get('theme')==='dark'?'dark':'light'
  const seed=routes[screen]?`<script>sessionStorage.setItem('ea_access_token',${JSON.stringify(token)});sessionStorage.setItem('ea_user',${JSON.stringify(JSON.stringify(user))});localStorage.setItem('ea_theme',${JSON.stringify(theme)});location.replace(${JSON.stringify(routes[screen])});</script>`:''
  res.writeHead(200,{'Content-Type':'text/html; charset=utf-8'});res.end(`<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>反馈调整预览</title><body><nav aria-label="页面预览">${Object.entries(routes).map(([s])=>`<p><a href="?screen=${s}">${s}</a></p>`).join('')}</nav>${seed}</body></html>`);return
 }
 if(!p.startsWith('/api/'))return next()
 if(req.headers.authorization!==`Bearer ${token}`)return json(res,null,401)
 if(p==='/api/users/me'){if(req.method==='PUT')Object.assign(user,await read(req));return json(res,user)}
 if(p==='/api/study/stats')return json(res,{totalAnswered:1824,totalCorrect:1523,accuracy:83.5,todayAnswered:92,streakDays:12,favoriteCount:36,wrongCount:18,daily:[]})
 if(p==='/api/admin/stats/overview')return json(res,{userCount:128,questionCount:260,todayActiveUsers:18,todayAnswerCount:92,totalAnswerCount:1824,accuracy:83.5})
 if(p==='/api/admin/stats/trend')return json(res,{dates:Array.from({length:30},(_,i)=>`10-${String(i+1).padStart(2,'0')}`),registrations:Array.from({length:30},(_,i)=>i%5),answers:Array.from({length:30},(_,i)=>20+i*2)})
 if(p==='/api/admin/stats/top-wrong')return json(res,[])
 if(p==='/api/subjects')return json(res,[subject])
 if(p==='/api/categories')return json(res,[{id:11,name:'网络协议',parentId:null,sort:1,children:[]}])
 if(p==='/api/upload'){for await(const chunk of req){};return json(res,{id:991,url:'/api/files/991'})}
 if(p==='/api/import-tasks'&&req.method==='POST'){task={...task,...await read(req),status:'UPLOADED'};return json(res,task)}
 if(p==='/api/import-tasks/21/parse'){task.status='PARSING';return json(res,task)}
 if(p==='/api/import-tasks/21/ai-extract'){task.status='REVIEWING';return json(res,task)}
 if(p==='/api/import-tasks/21/preview')return json(res,task)
 return json(res,null,404)
})}}
const server=await createServer({root:frontend,configFile:path.join(frontend,'vite.config.ts'),plugins:[preview],server:{host:'127.0.0.1',port:5186,strictPort:true}})
await server.listen();console.log('Feedback preview: http://127.0.0.1:5186/__ui-preview')
