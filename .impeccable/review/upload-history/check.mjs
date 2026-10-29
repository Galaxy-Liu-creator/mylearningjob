import {createRequire} from 'node:module'
import fs from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
const root=fileURLToPath(new URL('../../../',import.meta.url)).replace(/\/$/,'')
const require=createRequire(root+'/frontend/package.json'),{chromium}=require('playwright')
const out=root+'/.impeccable/review/upload-history',checks=[],errors=[],accessibility=[]
const browser=await chromium.launch({executablePath:'/usr/bin/google-chrome',headless:true,args:['--no-sandbox']})
const context=await browser.newContext({viewport:{width:1440,height:900},reducedMotion:'reduce'})
await context.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//,r=>r.fulfill({status:200,contentType:'text/css',body:''}))
const page=await context.newPage();page.setDefaultTimeout(15000);page.on('pageerror',e=>errors.push(e.message))
const check=(name,pass,detail)=>{checks.push({name,pass:!!pass,detail});if(!pass)console.log('FAIL',name,JSON.stringify(detail))}
const attempt=async(name,fn)=>{try{await fn()}catch(cause){check(name,false,cause.stack)}}
const frame=()=>page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))))
async function history(){await page.getByRole('button',{name:'上传历史',exact:true}).click();await page.locator('.history-table tbody tr').first().waitFor()}
async function form(){await page.getByRole('button',{name:'上传资料',exact:true}).click();await page.getByRole('radio',{name:/题库资料/}).waitFor()}
async function axe(name){await page.addScriptTag({path:require.resolve('axe-core/axe.min.js')});const violations=await page.evaluate(async()=>(await axe.run(document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa']}})).violations.map(v=>({id:v.id,impact:v.impact,targets:v.nodes.map(n=>n.target)})));accessibility.push({name,violations});check(name+' accessibility',!violations.length,violations)}
async function openSelect(name){const input=page.getByRole('combobox',{name,exact:true});await page.locator('.el-select').filter({has:input}).locator('.el-select__wrapper').click()}
async function chooseSubject(){await openSelect('所属学科');await page.getByRole('option',{name:'计算机网络',exact:true}).click()}
async function upload(name){await page.locator('input[type=file]').setInputFiles({name,mimeType:'application/pdf',buffer:Buffer.from('%PDF-isolated-upload-review')});await page.getByRole('button',{name:'开始智能入库',exact:true}).click();await page.getByText(name,{exact:true}).first().waitFor()}
try{
 await page.goto('http://127.0.0.1:5187/__upload-preview');await page.getByRole('radio',{name:/题库资料/}).waitFor()
 await attempt('focus style',async()=>{
  for(const name of ['所属学科','资料分类']){
   const input=page.getByRole('combobox',{name,exact:true});await openSelect(name);const style=await input.evaluate(e=>({outline:getComputedStyle(e).outlineStyle,shadow:getComputedStyle(e).boxShadow,wrapperShadow:getComputedStyle(e.closest('.el-select__wrapper')).boxShadow,border:getComputedStyle(e.closest('.el-select__wrapper')).borderTopWidth}));check(name+' focus has border without inner halo',style.outline==='none'&&style.shadow==='none'&&style.wrapperShadow==='none'&&style.border==='1px',style);await page.keyboard.press('Escape')
  }
 })
 for(const theme of ['light','dark']){
  await attempt(theme+' layouts',async()=>{
   if(theme==='dark')await page.getByRole('button',{name:'切换到夜间模式',exact:true}).click()
   for(const screen of ['form','history']){
    if(screen==='form')await form();else await history()
    for(const [width,height,label]of [[1024,768,'1024'],[1440,900,'1440'],[1920,1080,'1920'],[1024,600,'short'],[720,450,'zoom200']]){
     await page.setViewportSize({width,height});await frame()
     const layout=await page.evaluate(()=>({doc:document.documentElement.scrollWidth,width:innerWidth}));check(theme+' '+screen+' '+label+' fits desktop',layout.doc<=width+1,layout)
     if(screen==='form'){await page.getByRole('button',{name:'开始智能入库',exact:true}).scrollIntoViewIfNeeded();check(theme+' submit reachable '+label,await page.getByRole('button',{name:'开始智能入库',exact:true}).evaluate(e=>e.getBoundingClientRect().bottom<=innerHeight+1));await page.evaluate(()=>scrollTo(0,0))}
     if(label==='1440')await page.screenshot({path:out+'/'+screen+'-'+theme+'.png'})
    }
    await page.setViewportSize({width:1440,height:900});await axe(theme+' '+screen)
   }
  })
 }
 await attempt('draft survives navigation',async()=>{
  await form();await chooseSubject();await page.locator('input[type=file]').setInputFiles({name:'未开始的资料.pdf',mimeType:'application/pdf',buffer:Buffer.from('%PDF-draft')})
  await page.locator('.app-sidebar a[href="/subjects"]').click();await page.waitForURL('**/subjects');await page.locator('.app-sidebar a[href="/import/upload"]').click();await page.getByText('未开始的资料.pdf',{exact:true}).waitFor();check('selected file remains after returning',true)
 })
 await attempt('background upload and history',async()=>{
  await page.locator('input[type=file]').setInputFiles({name:'跨页面持续上传.pdf',mimeType:'application/pdf',buffer:Buffer.from('%PDF-background-file')});await page.getByRole('button',{name:'开始智能入库',exact:true}).click();await page.getByText('跨页面持续上传.pdf',{exact:true}).waitFor()
  const finished=page.waitForResponse(r=>/\/api\/import-uploads\/\d+\/file$/.test(r.url()))
  await page.locator('.app-sidebar a[href="/subjects"]').click();await page.waitForURL('**/subjects');const response=await finished;check('file transfer completes while another page is open',response.status()===200)
  await page.locator('.app-sidebar a[href="/import/upload"]').click();const row=page.locator('.history-table tbody tr').filter({hasText:'跨页面持续上传.pdf'});await row.getByRole('link',{name:'查看预览',exact:true}).waitFor();check('returning opens preserved history with server progress',await page.getByRole('button',{name:'上传历史',exact:true}).getAttribute('aria-current')==='page')
  check('server processing reaches preview without page-owned polling',await row.innerText().then(text=>text.includes('待核对')))
  await row.getByRole('link',{name:'查看预览',exact:true}).click();await page.waitForURL('**/import/*/preview');check('history opens protected preview route',/\/import\/\d+\/preview$/.test(page.url()))
  await page.locator('.app-sidebar a[href="/import/upload"]').click();await page.locator('.history-table tbody tr').filter({hasText:'跨页面持续上传.pdf'}).waitFor()
  await page.reload();await page.getByRole('button',{name:'上传历史',exact:true}).click();await page.getByText('跨页面持续上传.pdf',{exact:true}).waitFor();check('full reload restores server history',true)
 })
 await attempt('failed uploads are traceable and retry keeps old row',async()=>{
  await form();await chooseSubject();await upload('上传失败示例.pdf');const row=page.locator('.history-table tbody tr').filter({hasText:'上传失败示例.pdf'});await row.getByRole('button',{name:'重新上传',exact:true}).waitFor();check('upload failure stores reason and stage',await row.innerText().then(text=>text.includes('文件扫描未通过')&&text.includes('文件上传')))
  await row.getByRole('button',{name:'重新上传',exact:true}).click();check('retry prefills subject and requires a new file',await page.getByRole('combobox',{name:'所属学科',exact:true}).evaluate(e=>e.closest('.el-select').textContent.includes('计算机网络'))&&await page.getByRole('button',{name:'选择文件',exact:true}).isVisible())
  await upload('AI失败示例.pdf');const aiRow=page.locator('.history-table tbody tr').filter({hasText:'AI失败示例.pdf'});await aiRow.getByRole('button',{name:'重新上传',exact:true}).waitFor();check('AI failure remains queryable',await aiRow.innerText().then(text=>text.includes('AI 整理失败')))
  check('previous failed attempt remains in history',await page.getByText('上传失败示例.pdf',{exact:true}).count()===1)
  await page.screenshot({path:out+'/history-failures.png'})
 })
 await attempt('server filters and pagination',async()=>{
  await openSelect('筛选上传状态');await page.getByRole('option',{name:'失败',exact:true}).click();await page.waitForTimeout(100);check('failed filter excludes completed rows',await page.locator('.history-table tbody tr').allInnerTexts().then(rows=>rows.length>0&&rows.every(text=>text.includes('失败'))))
  await openSelect('筛选上传状态');await page.getByRole('option',{name:'全部状态',exact:true}).click();await page.getByRole('textbox',{name:'搜索上传文件'}).fill('历史资料 1.pdf');await page.getByRole('button',{name:'搜索',exact:true}).click();await page.getByText('历史资料 1.pdf',{exact:true}).waitFor();check('search reaches records beyond initial page',await page.locator('.history-table tbody tr').count()===1)
  await page.getByRole('textbox',{name:'搜索上传文件'}).fill('');await page.getByRole('button',{name:'搜索',exact:true}).click();await page.getByRole('button',{name:'下一页',exact:true}).click();await page.waitForTimeout(100);check('history supports server pagination',await page.getByTestId('pagination-summary').innerText().then(text=>text.includes('第 2 页')))
 })
 await attempt('history read failure and recovery',async()=>{
  await page.route('**/api/import-uploads?*',r=>r.fulfill({status:503,json:{code:50000,message:'示例：历史暂不可用'}}));await page.getByRole('button',{name:'上传历史',exact:true}).click();await page.getByRole('button',{name:'重新加载',exact:true}).waitFor();check('history failure explicit with retry',true);await page.unroute('**/api/import-uploads?*');await page.getByRole('button',{name:'重新加载',exact:true}).click();await page.waitForTimeout(100);check('history retry restores table',await page.locator('.history-table tbody tr').count()>0&&!await page.getByRole('button',{name:'重新加载',exact:true}).count())
 })
 await attempt('account isolation',async()=>{
  await page.goto('http://127.0.0.1:5187/__upload-preview?user=other');await history();check('another account sees only its own uploads',await page.locator('.history-table tbody tr').allInnerTexts().then(rows=>rows.length===1&&rows[0].includes('另一个账号的资料.pdf')))
 })
 check('no browser runtime errors',!errors.length,errors)
}finally{
 const report={checks,accessibility,errors,passed:checks.filter(c=>c.pass).length,total:checks.length};await fs.writeFile(out+'/report.json',JSON.stringify(report,null,2));console.log(JSON.stringify({passed:report.passed,total:report.total,failed:checks.filter(c=>!c.pass),errors}));await browser.close();if(report.passed!==report.total)process.exitCode=1
}
