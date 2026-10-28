import {createRequire} from 'node:module'
import fs from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
const root=fileURLToPath(new URL('../../../',import.meta.url)).replace(/\/$/,'')
const require=createRequire(root+'/frontend/package.json'),{chromium}=require('playwright')
const out=root+'/.impeccable/review/auto-refresh',checks=[],errors=[],accessibility=[]
const browser=await chromium.launch({executablePath:'/usr/bin/google-chrome',headless:true,args:['--no-sandbox']})
const context=await browser.newContext({viewport:{width:1440,height:900},reducedMotion:'reduce'})
await context.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//,r=>r.fulfill({status:200,contentType:'text/css',body:''}))
const page=await context.newPage();page.setDefaultTimeout(12000);page.on('pageerror',e=>errors.push(e.message))
const check=(name,pass,detail)=>{checks.push({name,pass:!!pass,detail});if(!pass)console.log('FAIL',name,JSON.stringify(detail))}
const frame=()=>page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))))
let calls=0,fail=false,release
let hold=false
const response={userCount:128,questionCount:260,todayActiveUsers:18,todayAnswerCount:92,totalAnswerCount:1824,accuracy:83.5}
await page.route('**/api/admin/stats/overview',async route=>{calls++;if(hold)await new Promise(resolve=>{release=resolve});await route.fulfill({status:fail?503:200,json:{code:fail?50000:200,message:fail?'示例网络中断':'ok',data:{...response}}})})
try{
 await page.clock.install()
 await page.goto('http://127.0.0.1:5186/__ui-preview?screen=dashboard')
 await page.locator('.metric-chart canvas').first().waitFor();await page.evaluate(()=>document.fonts.ready)
 await page.clock.pauseAt(new Date(Date.now()+1000))
 check('manual refresh button removed',await page.getByRole('button',{name:'刷新',exact:true}).count()===0)
 await page.locator('.trend-data summary').click();await page.evaluate(()=>scrollTo(0,620))
 const before=await page.evaluate(async()=>{
  const {default:echarts}=await import('/src/utils/echarts.ts');window.savedCharts=[...document.querySelectorAll('.echart')].map(e=>({el:e,canvas:e.querySelector('canvas'),chart:echarts.getInstanceByDom(e)}));window.savedCharts.at(-1).chart.dispatchAction({type:'legendUnSelect',name:'新增注册'})
  window.savedImages=window.savedCharts.map(c=>c.canvas.toDataURL());window.removedCharts=0;window.skeletonShown=false;window.redraws=0
  for(const item of window.savedCharts)item.chart.on('rendered',()=>window.redraws++)
  const observer=new MutationObserver(records=>{for(const record of records){for(const n of record.removedNodes)if(n.nodeType===1&&(n.matches?.('canvas,.echart')||n.querySelector?.('canvas,.echart')))window.removedCharts++;for(const n of record.addedNodes)if(n.nodeType===1&&(n.matches?.('.el-skeleton')||n.querySelector?.('.el-skeleton')))window.skeletonShown=true}});observer.observe(document.querySelector('.admin-dash'),{subtree:true,childList:true});window.pollObserver=observer
  return {scroll:scrollY,top:document.querySelector('.metrics').getBoundingClientRect().top,height:document.querySelector('.metrics').getBoundingClientRect().height}
 })
 await page.clock.runFor(100);await page.evaluate(()=>{window.savedImages=window.savedCharts.map(c=>c.canvas.toDataURL());window.redraws=0})
 await page.clock.fastForward(60_000);await page.waitForFunction(()=>document.querySelector('.metric-chart strong')?.textContent==='128人');await page.waitForTimeout(50)
 check('one background read after 60 seconds',calls===2,{calls})
 check('unchanged data does not redraw',await page.evaluate(()=>window.redraws===0))
 hold=true;response.userCount=129
 await page.clock.fastForward(60_000);await page.waitForFunction(()=>document.querySelector('.metric-chart strong')?.textContent==='128人')
 check('old content visible while next read pending',await page.evaluate(()=>!document.querySelector('.el-skeleton')&&window.savedCharts.every((c,i)=>c.canvas.toDataURL()===window.savedImages[i])))
 hold=false;release();await page.getByText('129',{exact:false}).first().waitFor();await page.waitForFunction(()=>document.querySelector('.metric-chart strong')?.textContent==='129人')
 const after=await page.evaluate(()=>({sameCharts:window.savedCharts.every(c=>c.el.isConnected&&c.el.querySelector('canvas')===c.canvas),removed:window.removedCharts,skeleton:window.skeletonShown,scroll:scrollY,top:document.querySelector('.metrics').getBoundingClientRect().top,height:document.querySelector('.metrics').getBoundingClientRect().height,details:document.querySelector('.trend-data').open,legend:window.savedCharts.at(-1).chart.getOption().legend[0].selected['新增注册']}))
 check('data updates without replacing chart or showing skeleton',after.sameCharts&&!after.removed&&!after.skeleton,after)
 check('scroll and section size remain stable',after.scroll===before.scroll&&after.top===before.top&&after.height===before.height,{before,after})
 check('expanded details and legend selection remain',after.details&&after.legend===false,after)
 fail=true;await page.clock.fastForward(60_000);await page.locator('.refresh-status').filter({hasText:'自动更新失败'}).waitFor()
 check('failed refresh retains previous values and charts',await page.locator('.metric-chart strong').first().innerText()==='129人'&&await page.evaluate(()=>window.savedCharts.every(c=>c.el.isConnected)))
 check('background errors use inline status without floating toast',await page.locator('.el-message').count()===0)
 fail=false;response.userCount=130;await page.clock.fastForward(60_000);await page.waitForFunction(()=>document.querySelector('.metric-chart strong')?.textContent==='130人'&&!document.querySelector('.refresh-status')?.textContent)
 check('next interval recovers and clears error',true)
 await page.clock.resume();await page.evaluate(()=>scrollTo(0,0))
 for(const theme of ['light','dark']){
  if(theme==='dark')await page.getByRole('button',{name:'切换到夜间模式',exact:true}).click()
  for(const [width,height,label]of [[1024,768,'1024'],[1440,900,'1440'],[1920,1080,'1920'],[1024,600,'short'],[720,450,'zoom200']]){
   await page.setViewportSize({width,height});await frame()
   check(theme+' '+label+' layout fits',await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1&&document.querySelectorAll('.metric-chart').length===6))
   if(label==='1440')await page.screenshot({path:out+'/dashboard-'+theme+'.png'})
  }
  await page.setViewportSize({width:1440,height:900});await page.addScriptTag({path:require.resolve('axe-core/axe.min.js')})
  const violations=await page.evaluate(async()=>(await axe.run(document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa']}})).violations.map(v=>({id:v.id,targets:v.nodes.map(n=>n.target)})));accessibility.push({theme,violations});check(theme+' accessibility',!violations.length,violations)
 }
 const callsBeforeLeave=calls;await page.goto('http://127.0.0.1:5186/__ui-preview');await page.clock.fastForward(180_000)
 check('leaving page stops periodic reads',calls===callsBeforeLeave,{callsBeforeLeave,calls})
 check('no runtime errors',!errors.length,errors)
}finally{
 const report={checks,accessibility,errors,passed:checks.filter(c=>c.pass).length,total:checks.length};await fs.writeFile(out+'/report.json',JSON.stringify(report,null,2));console.log(JSON.stringify({passed:report.passed,total:report.total,failed:checks.filter(c=>!c.pass),errors}));await browser.close();if(report.passed!==report.total)process.exitCode=1
}
