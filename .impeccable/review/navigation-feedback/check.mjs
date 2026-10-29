import {createRequire} from 'node:module'
import fs from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
const root=fileURLToPath(new URL('../../../',import.meta.url)).replace(/\/$/,''),require=createRequire(root+'/frontend/package.json')
const {chromium}=require('playwright'),out=root+'/.impeccable/review/navigation-feedback'
const checks=[],errors=[],accessibility=[]
const browser=await chromium.launch({executablePath:'/usr/bin/google-chrome',headless:true,args:['--no-sandbox']})
const context=await browser.newContext({viewport:{width:1440,height:900},reducedMotion:'reduce'})
await context.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//,r=>r.fulfill({status:200,contentType:'text/css',body:''}))
const page=await context.newPage();page.setDefaultTimeout(15000);page.on('pageerror',e=>errors.push(e.message))
let answerWrites=0;page.on('request',r=>{if(r.method()==='POST'&&/\/submit|\/self-grade/.test(r.url()))answerWrites++})
const check=(name,pass,detail)=>{checks.push({name,pass:!!pass,detail});if(!pass)console.log('FAIL',name,JSON.stringify(detail))}
async function attempt(name,fn){try{await fn()}catch(cause){check(name,false,cause.stack)}}
async function entry(screen,theme='light'){
 await page.goto(`http://127.0.0.1:5188/__ui-preview?screen=${screen}&theme=${theme}`)
 await page.waitForURL(screen==='catalog'?'**/subjects':screen==='subject'?'**/subjects/3/resources':screen==='questions'?'**/subjects/3/questions':'**/practice')
 if(screen==='catalog')await page.locator('.catalog-card').first().waitFor()
 else if(screen==='subject')await page.locator('.subject-back').waitFor()
 else if(screen==='questions')await page.locator('[data-testid=subject-questions-page][data-state=ready]').waitFor()
 else await page.locator('[data-testid=practice-page]').waitFor()
 const dark=await page.locator('html').evaluate(e=>e.classList.contains('dark'));if(dark!==(theme==='dark'))await page.getByRole('button',{name:theme==='dark'?'切换到夜间模式':'切换到日间模式',exact:true}).click()
}
async function axe(name){await page.addScriptTag({path:require.resolve('axe-core/axe.min.js')});const violations=await page.evaluate(async()=>(await axe.run(document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa']}})).violations.map(v=>({id:v.id,impact:v.impact,targets:v.nodes.map(n=>n.target)})));accessibility.push({name,violations});check(name+' accessibility',!violations.length,violations)}
try{
 for(const theme of ['light','dark'])for(const screen of ['catalog','subject','questions','answers','practice'])await attempt(theme+' '+screen+' layouts',async()=>{
  await entry(screen,theme)
  check(theme+' '+screen+' correct theme rendered',await page.locator('html').evaluate(e=>e.classList.contains('dark'))===(theme==='dark'))
  for(const [width,height,label] of [[1024,768,'1024'],[1440,900,'1440'],[1920,1080,'1920'],[1024,600,'short'],[720,450,'zoom200']]){
   await page.setViewportSize({width,height});await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))))
   const state=await page.evaluate(()=>({doc:document.documentElement.scrollWidth,width:innerWidth}));check(`${theme} ${screen} ${label} fits`,state.doc<=width+1,state)
   if(screen==='subject')check(`${theme} back link reachable ${label}`,await page.getByRole('link',{name:'返回学科中心',exact:true}).isVisible())
   if(screen==='answers')check(`${theme} answer exit reachable ${label}`,await page.getByRole('button',{name:'退出查看',exact:true}).isVisible())
   if(label==='1440')await page.screenshot({path:`${out}/${screen}-${theme}.png`})
  }
  await page.setViewportSize({width:1440,height:900});await axe(theme+' '+screen)
 })
 await attempt('return to subject center',async()=>{
  await entry('subject');await page.getByRole('link',{name:'返回学科中心',exact:true}).click();await page.waitForURL('**/subjects');check('direct subject entry returns to center',true)
  const card=page.locator('.catalog-card').filter({hasText:'计算机网络与信息安全'});check('catalog shows both set and question totals',await card.innerText().then(t=>t.includes('13 套 · 共 260 道')))
  await card.getByRole('link',{name:'计算机网络与信息安全题库，13套，共260道',exact:true}).click();await page.locator('.set-overview').waitFor();check('question library shows total sets and questions',await page.locator('.set-overview').innerText()==='13 套 · 共 260 道')
  await page.getByRole('searchbox',{name:'搜索套题'}).fill('第 4 套');check('search summary follows matching sets',await page.locator('.set-overview').innerText()==='1 套 · 共 20 道')
 })
 await attempt('answer exit preserves read-only behavior',async()=>{
  await entry('answers');const before=answerWrites
  await page.getByRole('button',{name:'退出查看',exact:true}).click();await page.waitForURL('**/subjects/3/questions')
  check('answer exit returns to originating library',true);check('answer exit clears review session without writes',answerWrites===before&&await page.evaluate(()=>sessionStorage.getItem('ea_practice_session')===null))
  await entry('answers');await page.evaluate(()=>{const s=JSON.parse(sessionStorage.getItem('ea_practice_session'));delete s.source.subjectId;sessionStorage.setItem('ea_practice_session',JSON.stringify(s))});await page.reload();await page.getByRole('button',{name:'退出查看',exact:true}).click();await page.waitForURL('**/subjects');check('missing subject source exits to center',true)
 })
 for(const theme of ['light','dark'])await attempt(theme+' red markers and draft state',async()=>{
  await entry('practice',theme)
  const draft=page.locator('.palette-cell[data-question-index="1"]'),marked=page.locator('.palette-cell[data-question-index="2"]')
  const colors=await page.locator('.palette').evaluate(e=>({draft:getComputedStyle(e.querySelector('[data-question-index="1"]')).borderColor,marked:getComputedStyle(e.querySelector('[data-question-index="2"]')).borderColor,red:getComputedStyle(e).getPropertyValue('--danger-600').trim()}))
  check(theme+' draft and marked use distinct colors',colors.draft!==colors.marked,colors)
  check(theme+' marked cell has red flag',await marked.locator('.palette-mark').count()===1)
  await page.getByRole('button',{name:'标记复查',exact:true}).click();const current=page.locator('.palette-cell[data-question-index="0"]')
  check(theme+' current marked question remains visibly marked',await current.evaluate(e=>e.classList.contains('is-current')&&e.classList.contains('is-marked')&&getComputedStyle(e).outlineStyle==='solid'))
  await draft.click();await page.getByRole('button',{name:'标记复查',exact:true}).click();check(theme+' drafted and marked meanings both remain',await draft.getAttribute('aria-label').then(t=>t.includes('未保存')&&t.includes('已标记')))
  await page.getByRole('button',{name:'标记复查',exact:true}).click();await current.click();check(theme+' unmark restores gold unsaved state',await draft.evaluate(e=>e.classList.contains('is-drafted')&&!e.classList.contains('is-marked')))
  await page.screenshot({path:`${out}/markers-${theme}.png`});await axe(theme+' marked current question')
  await page.getByRole('button',{name:'退出练习',exact:true}).click();await page.getByRole('dialog',{name:'还有未完成题目'}).waitFor();check(theme+' practice exit still protects unfinished work',true)
  await page.getByRole('button',{name:'直接退出',exact:true}).click();await page.waitForURL('**/subjects/3/questions');check(theme+' practice exit keeps original destination',true)
 })
 await attempt('full practice entry preserved',async()=>{
  await entry('questions');await page.getByRole('button',{name:'完整练习',exact:true}).first().click();await page.waitForURL('**/practice');check('full practice keeps exit and submit actions',await page.getByRole('button',{name:'退出练习',exact:true}).isVisible()&&await page.getByTestId('finish-practice').isVisible())
 })
 check('no browser runtime errors',!errors.length,errors)
}finally{
 const report={checks,accessibility,errors,passed:checks.filter(c=>c.pass).length,total:checks.length};await fs.writeFile(out+'/report.json',JSON.stringify(report,null,2));console.log(JSON.stringify({passed:report.passed,total:report.total,failed:checks.filter(c=>!c.pass),errors}));await browser.close();if(report.passed!==report.total)process.exitCode=1
}
