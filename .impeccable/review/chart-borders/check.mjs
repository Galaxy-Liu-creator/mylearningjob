import {createRequire} from 'node:module'
import fs from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
const root=fileURLToPath(new URL('../../../',import.meta.url)).replace(/\/$/,'')
const require=createRequire(root+'/frontend/package.json'),{chromium}=require('playwright')
const out=root+'/.impeccable/review/chart-borders',checks=[],errors=[],accessibility=[]
const browser=await chromium.launch({executablePath:'/usr/bin/google-chrome',headless:true,args:['--no-sandbox']})
const context=await browser.newContext({viewport:{width:1440,height:900},reducedMotion:'reduce'})
await context.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//,r=>r.fulfill({status:200,contentType:'text/css',body:''}))
const page=await context.newPage();page.on('pageerror',e=>errors.push(e.message));page.setDefaultTimeout(10000)
const check=(name,pass,detail)=>checks.push({name,pass:!!pass,detail})
try{
 for(const theme of ['light','dark']){
  await page.goto('http://127.0.0.1:5186/__ui-preview?screen=dashboard&theme='+theme);await page.locator('.metric-chart canvas').first().waitFor();await page.evaluate(()=>document.fonts.ready)
  for(const [width,height,label]of [[1024,768,'1024'],[1440,900,'1440'],[1920,1080,'1920'],[1024,600,'short'],[720,450,'zoom200']]){
   await page.setViewportSize({width,height});await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))))
   const result=await page.evaluate(async()=>{const {default:echarts}=await import('/src/utils/echarts.ts');return {overflow:document.documentElement.scrollWidth>innerWidth+1,charts:[...document.querySelectorAll('.metric-chart')].map(e=>{const s=getComputedStyle(e),canvas=e.querySelector('.echart'),c=echarts.getInstanceByDom(canvas);return {border:s.borderTopWidth,style:s.borderTopStyle,color:s.borderTopColor,radius:s.borderRadius,padding:s.paddingLeft,canvasFits:Math.abs(c.getWidth()-canvas.clientWidth)<=1&&canvas.getBoundingClientRect().right<=e.getBoundingClientRect().right}})}})
   check(theme+' '+label+' six bordered charts',!result.overflow&&result.charts.length===6&&result.charts.every(c=>c.border==='1px'&&c.style==='solid'&&c.radius==='12px'&&c.padding==='24px'&&c.canvasFits),result)
   if(label==='1440')await page.screenshot({path:out+'/dashboard-'+theme+'.png'})
  }
  await page.setViewportSize({width:1440,height:900});await page.addScriptTag({path:require.resolve('axe-core/axe.min.js')})
  const violations=await page.evaluate(async()=>(await axe.run(document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa']}})).violations.map(v=>({id:v.id,targets:v.nodes.map(n=>n.target)})));accessibility.push({theme,violations});check(theme+' accessibility',!violations.length,violations)
  await page.getByRole('button',{name:'刷新',exact:true}).click();await page.locator('.metric-chart canvas').first().waitFor();check(theme+' refresh preserves six frames',await page.locator('.metric-chart').count()===6)
 }
 check('no runtime errors',!errors.length,errors)
}finally{
 const report={checks,accessibility,errors,passed:checks.filter(c=>c.pass).length,total:checks.length};await fs.writeFile(out+'/report.json',JSON.stringify(report,null,2));console.log(JSON.stringify({passed:report.passed,total:report.total,failed:checks.filter(c=>!c.pass),errors}));await browser.close();if(report.passed!==report.total)process.exitCode=1
}
