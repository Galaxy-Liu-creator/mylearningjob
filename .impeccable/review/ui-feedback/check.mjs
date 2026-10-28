import { createRequire } from 'node:module'
import fs from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
const root=fileURLToPath(new URL('../../../',import.meta.url)).replace(/\/$/,'')
const require=createRequire(root+'/frontend/package.json'),{chromium}=require('playwright')
const out=root+'/.impeccable/review/ui-feedback', base='http://127.0.0.1:5186'
const browser=await chromium.launch({executablePath:'/usr/bin/google-chrome',headless:true,args:['--no-sandbox']})
const context=await browser.newContext({viewport:{width:1440,height:900},reducedMotion:'reduce'})
await context.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//,r=>r.fulfill({status:200,contentType:'text/css',body:''}))
const page=await context.newPage(),checks=[],accessibility=[],errors=[]
page.setDefaultTimeout(10000);page.on('pageerror',e=>errors.push(e.message))
const check=(name,pass,detail)=>{checks.push({name,pass:!!pass,...(detail===undefined?{}:{detail})});if(!pass)console.log('FAIL',name,JSON.stringify(detail))}
const frame=()=>page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))))
async function ready(screen){await page.locator(screen==='dashboard'?'.metric-chart canvas':screen==='profile'?'.identity-metrics dd':'.type-options').first().waitFor();if(screen==='profile')await page.waitForFunction(()=>document.querySelectorAll('.identity-metrics dd').length===6);await page.evaluate(()=>document.fonts.ready);await frame()}
async function open(screen,theme='light'){await page.goto(base+'/__ui-preview?screen='+screen+'&theme='+theme);await ready(screen)}
async function axe(name){await page.addScriptTag({path:require.resolve('axe-core/axe.min.js')});const violations=await page.evaluate(async()=>(await axe.run(document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa']}})).violations.map(v=>({id:v.id,impact:v.impact,targets:v.nodes.map(n=>n.target)})));accessibility.push({name,violations});check(name+' accessibility',!violations.length,violations)}
async function attempt(name,run){try{await run()}catch(error){check(name,false,error.stack)}}
try{
 for(const screen of ['dashboard','profile','upload']){
  await attempt(screen+' layouts',async()=>{
   await open(screen)
   for(const [width,height,label]of [[1024,768,'1024'],[1440,900,'1440'],[1920,1080,'1920'],[1024,600,'short'],[720,450,'zoom200']]){
    await page.setViewportSize({width,height});await frame()
    const layout=await page.evaluate(()=>({doc:document.documentElement.scrollWidth,viewport:innerWidth,overflows:[...document.querySelectorAll('main .echart,main .learning-metric,main input,main textarea')].filter(e=>e.getBoundingClientRect().right>innerWidth+1).map(e=>e.className)}))
    check(screen+' '+label+' fits viewport',layout.doc<=width+1&&!layout.overflows.length,layout)
    if(screen==='dashboard'){
     const charts=await page.evaluate(async()=>{const {default:echarts}=await import('/src/utils/echarts.ts');return [...document.querySelectorAll('.metric-chart .echart')].map(e=>{const c=echarts.getInstanceByDom(e);return {width:c.getWidth(),container:e.clientWidth,type:c.getOption().series[0].type,aria:e.getAttribute('aria-label')}})})
     check('six ECharts resize at '+label,charts.length===6&&charts.every(c=>c.width>0&&Math.abs(c.width-c.container)<=1&&c.aria!=='统计图表'),charts)
    }
    if(screen==='profile'){
     const grouping=await page.evaluate(()=>{const p=document.querySelector('.identity-person').getBoundingClientRect(),s=document.querySelector('.learning-rail').getBoundingClientRect();return {count:document.querySelectorAll('.identity-banner .learning-metric').length,beside:s.left>=p.right,inside:!!document.querySelector('.identity-banner .learning-rail')}})
     check('profile metrics grouped '+label,grouping.count===6&&grouping.inside&&(width<1024||grouping.beside),grouping)
    }
    if(screen==='upload'){
     await page.getByRole('button',{name:'开始智能入库',exact:true}).scrollIntoViewIfNeeded()
     check('upload submit reachable '+label,await page.getByRole('button',{name:'开始智能入库',exact:true}).evaluate(e=>e.getBoundingClientRect().bottom<=innerHeight+1))
     await page.evaluate(()=>scrollTo(0,0))
    }
    await page.screenshot({path:out+'/'+screen+'-'+label+'.png',fullPage:false})
   }
   await page.setViewportSize({width:1440,height:900});await axe(screen+' light')
   await open(screen,'dark');await axe(screen+' dark');await page.screenshot({path:out+'/'+screen+'-dark.png'})
  })
 }
 await attempt('chart data',async()=>{
  await open('dashboard')
  const data=await page.evaluate(async()=>{const {default:echarts}=await import('/src/utils/echarts.ts');return [...document.querySelectorAll('.metric-chart .echart')].map(e=>{const o=echarts.getInstanceByDom(e).getOption();return {type:o.series[0].type,data:o.series[0].data,animation:o.animation}})})
  check('five counts and one percentage gauge use actual values',JSON.stringify(data.map(c=>c.type))===JSON.stringify(['bar','bar','bar','bar','bar','gauge'])&&JSON.stringify(data.map(c=>typeof c.data[0]==='object'?c.data[0].value:c.data[0]))===JSON.stringify([128,260,18,92,1824,83.5]),data)
  check('charts respect reduced motion',data.every(c=>c.animation===false))
  await page.route('**/api/admin/stats/overview',r=>r.fulfill({json:{code:200,data:{userCount:2,questionCount:0,todayActiveUsers:0,todayAnswerCount:0,totalAnswerCount:0,accuracy:0}}}))
  await page.getByRole('button',{name:'刷新',exact:true}).click();await ready('dashboard');check('zero values stay visible',await page.locator('.metric-chart strong').allTextContents().then(a=>a.join('|')==='2人|0题|0人|0次|0次|0%'));await page.screenshot({path:out+'/dashboard-zero.png'});await page.unroute('**/api/admin/stats/overview')
 })
 await attempt('profile edit preserved',async()=>{
  await open('profile');await page.getByLabel('展示昵称',{exact:false}).fill('隔离示例昵称');await page.getByRole('button',{name:'取消修改',exact:true}).click();check('profile cancel restores value',await page.getByLabel('展示昵称',{exact:false}).inputValue()==='林同学')
  await page.getByLabel('个人简介',{exact:true}).fill('隔离示例：资料布局调整检查');await page.getByRole('button',{name:'保存资料',exact:true}).click();await page.getByText('资料已保存',{exact:true}).waitFor();check('profile save and identity update',await page.locator('.identity-bio').innerText()==='隔离示例：资料布局调整检查')
  check('avatar control retained',await page.getByRole('button',{name:'更换头像',exact:true}).isVisible())
 })
 await attempt('upload controls preserved',async()=>{
  await open('upload');check('upload heading is semantic only',await page.locator('h1').evaluate(e=>e.textContent==='资料入库'&&e.getBoundingClientRect().height<=1));check('upload decorative labels removed',!await page.getByText(/KNOWLEDGE INGESTION|SPECIFICATIONS|UPLOAD → EXTRACT → REVIEW|ELITE ACADEMY · KNOWLEDGE LIBRARY|个可选学科/).count())
  await page.getByRole('radio',{name:/学习资源/}).check();check('resource type selectable',await page.getByRole('radio',{name:/学习资源/}).isChecked());await page.getByRole('radio',{name:/题库资料/}).check()
  await page.goto(base+'/import/upload?subjectId=3');await ready('upload');check('subject prefill retained',await page.getByRole('combobox',{name:'所属学科'}).evaluate(e=>e.closest('.el-select').textContent.includes('计算机网络')))
  await page.locator('input[type=file]').setInputFiles({name:'示例资料.pdf',mimeType:'application/pdf',buffer:Buffer.from('%PDF-isolated-ui-fixture')});await page.getByText('上传完成，已准备就绪',{exact:true}).waitFor();check('upload completed in isolated API',true)
  await page.getByRole('button',{name:'开始智能入库',exact:true}).click();await page.getByRole('button',{name:'查看预览',exact:true}).waitFor();check('parse extract and preview action preserved',true)
  await page.getByRole('button',{name:'重置',exact:true}).click();check('reset clears selected file',!await page.getByText('示例资料.pdf',{exact:true}).count())
 })
 check('no browser runtime errors',!errors.length,errors)
}finally{
 const report={checks,accessibility,errors,passed:checks.filter(c=>c.pass).length,total:checks.length,failed:checks.filter(c=>!c.pass).length}
 await fs.writeFile(out+'/report.json',JSON.stringify(report,null,2));console.log(JSON.stringify({passed:report.passed,total:report.total,failed:report.failed,axeGroups:accessibility.length,errors}));await browser.close();if(report.failed)process.exitCode=1
}
