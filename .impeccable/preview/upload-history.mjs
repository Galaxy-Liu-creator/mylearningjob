// Synthetic loopback upload/history APIs. No request is forwarded to a business server.
import {fileURLToPath,pathToFileURL} from 'node:url'
import path from 'node:path'
const root=fileURLToPath(new URL('../../',import.meta.url)),frontend=path.join(root,'frontend')
const {createServer}=await import(pathToFileURL(path.join(frontend,'node_modules/vite/dist/node/index.js')).href)
const subject={id:3,name:'计算机网络',description:'网络协议与安全实践',sort:1,status:1,questionCount:20,resourceCount:6}
const users={90001:{id:90001,username:'upload-review',nickname:'林同学',role:'ROLE_ADMIN',createdAt:'2026-10-01T09:00:00',mustChangePassword:false},90002:{id:90002,username:'other-review',nickname:'另一位同学',role:'ROLE_USER',createdAt:'2026-10-01T09:00:00',mustChangePassword:false}}
let nextId=100
const rows=Array.from({length:14},(_,i)=>({id:i+1,owner:90001,requestId:'legacy-'+i,fileName:`历史资料 ${i+1}.pdf`,sizeBytes:2048+i*100,importType:i%2?'LEARNING_RESOURCE':'QUESTION_BANK',subjectId:3,subjectName:subject.name,categoryId:11,status:i===12?'FAILED':i%2?'PUBLISHED':'REVIEWING',phase:'LEGACY',taskId:1001+i,canPreview:i!==12,errorMessage:i===12?'文档加密或损坏，无法读取正文':null,failureStage:i===12?'PARSE':null,createdAt:`2026-10-29T08:${String(i).padStart(2,'0')}:00`,updatedAt:`2026-10-29T08:${String(i).padStart(2,'0')}:30`}))
rows.push({...rows[0],id:90,owner:90002,fileName:'另一个账号的资料.pdf'})
const json=(r,data,status=200)=>{r.writeHead(status,{'Content-Type':'application/json; charset=utf-8'});r.end(JSON.stringify({code:status===200?200:status===401?40100:status===404?40400:40000,message:status===200?'ok':'示例：上传失败',data}))}
const body=async req=>{let text='';for await(const chunk of req)text+=chunk;return JSON.parse(text||'{}')}
const sleep=ms=>new Promise(resolve=>setTimeout(resolve,ms))
function advance(row,status,phase=status){row.status=status;row.phase=phase;row.updatedAt='2026-10-29T09:00:30'}
const fixture={name:'upload-history-fixtures',configureServer(server){server.middlewares.use(async(req,res,next)=>{
 const url=new URL(req.url,'http://localhost'),p=url.pathname
 if(p==='/__upload-preview'){
  const user=users[url.searchParams.get('user')==='other'?90002:90001],theme=url.searchParams.get('theme')==='dark'?'dark':'light'
  res.writeHead(200,{'Content-Type':'text/html; charset=utf-8'});res.end(`<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>上传历史预览</title><script>sessionStorage.setItem('ea_access_token',${JSON.stringify('upload-fixture-'+user.id)});sessionStorage.setItem('ea_user',${JSON.stringify(JSON.stringify(user))});localStorage.setItem('ea_theme',${JSON.stringify(theme)});location.replace('/import/upload');</script></html>`);return
 }
 if(!p.startsWith('/api/'))return next()
 const actor=Number((req.headers.authorization||'').replace('Bearer upload-fixture-',''))
 if(!users[actor])return json(res,null,401)
 if(p==='/api/users/me')return json(res,users[actor])
 if(p==='/api/subjects')return json(res,[subject])
 if(p==='/api/subjects/3')return json(res,subject)
 if(p==='/api/categories')return json(res,[{id:11,name:'网络协议',parentId:null,sort:1,children:[]}])
 if(p==='/api/import-uploads'){
  if(req.method==='POST'){
   const data=await body(req),existing=rows.find(r=>r.owner===actor&&r.requestId===data.requestId)
   if(existing)return json(res,existing)
   const row={...data,id:++nextId,owner:actor,subjectName:subject.name,status:'UPLOADING',phase:'UPLOADING',taskId:null,canPreview:false,errorMessage:null,failureStage:null,createdAt:'2026-10-29T09:00:00',updatedAt:'2026-10-29T09:00:00'};rows.push(row);return json(res,row)
  }
  const group=url.searchParams.get('group'),keyword=url.searchParams.get('keyword')||'',active=['UPLOADING','VERIFYING','QUEUED','RUNNING','PARSING','AI_EXTRACTING']
  const found=rows.filter(r=>r.owner===actor&&r.fileName.includes(keyword)&&(!url.searchParams.get('subjectId')||r.subjectId===Number(url.searchParams.get('subjectId')))&&(!group||group==='ALL'||group==='ACTIVE'&&active.includes(r.status)||group==='FAILED'&&r.status==='FAILED'||group==='DONE'&&['REVIEWING','PUBLISHED','DONE','ARCHIVED'].includes(r.status))).sort((a,b)=>b.id-a.id)
  const page=Number(url.searchParams.get('page')||1),size=Number(url.searchParams.get('size')||10)
  return json(res,{records:found.slice((page-1)*size,page*size),total:found.length,page,size})
 }
 const match=p.match(/^\/api\/import-uploads\/(\d+)(\/file|\/interrupted)?$/)
 if(match){
  const row=rows.find(r=>r.id===Number(match[1])&&r.owner===actor);if(!row)return json(res,null,404)
  if(match[2]==='/file'){
   for await(const chunk of req){};advance(row,'VERIFYING');await sleep(1600)
   if(row.fileName.includes('上传失败')){advance(row,'FAILED');row.failureStage='UPLOAD';row.errorMessage='文件扫描未通过，请检查文件后重新上传';return json(res,row,400)}
   row.taskId=2000+row.id;advance(row,'QUEUED');json(res,row)
   setTimeout(()=>advance(row,'PARSING','RUNNING'),250)
   setTimeout(()=>advance(row,'AI_EXTRACTING','RUNNING'),900)
   setTimeout(()=>{if(row.fileName.includes('AI失败')){advance(row,'FAILED');row.failureStage='AI_EXTRACT';row.errorMessage='AI 整理失败，请稍后重新上传'}else{advance(row,'REVIEWING','DONE');row.canPreview=true}},2600)
   return
  }
  if(match[2]==='/interrupted'&&row.status==='UPLOADING'){advance(row,'FAILED');row.failureStage='UPLOAD';row.errorMessage='文件传输中断，请重新选择文件上传'}
  return json(res,row)
 }
 const taskMatch=p.match(/^\/api\/import-tasks\/(\d+)\/preview$/)
 if(taskMatch){const row=rows.find(r=>r.taskId===Number(taskMatch[1])&&r.owner===actor);if(!row)return json(res,null,404);return json(res,{id:row.taskId,ownerUserId:actor,fileName:row.fileName,storedFileId:991,subjectId:3,importType:row.importType,status:row.status,canEdit:row.status==='REVIEWING',canPublish:users[actor].role==='ROLE_ADMIN',legacyFrozen:false,version:1,createdAt:row.createdAt,aiResult:row.importType==='QUESTION_BANK'?JSON.stringify({chapters:[{title:'网络协议',questions:[{type:'SINGLE',content:'网络层的功能是什么？',options:[{label:'A',content:'路由与转发'},{label:'B',content:'信号传输'}],answer:'A',analysis:'网络层负责路由与转发。'}]}]}):JSON.stringify({title:'网络协议',blocks:[{title:'分层模型',summary:'协议分层与协作。',keyPoints:['路由与转发'],examples:[]}]})})}
 return json(res,null,404)
})}}
const server=await createServer({root:frontend,configFile:path.join(frontend,'vite.config.ts'),plugins:[fixture],server:{host:'127.0.0.1',port:5187,strictPort:true}})
await server.listen();console.log('Upload preview: http://127.0.0.1:5187/__upload-preview')
