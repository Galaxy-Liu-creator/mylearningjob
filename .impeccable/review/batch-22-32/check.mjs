import { createRequire } from 'node:module'
import fs from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
const root=fileURLToPath(new URL('../../../',import.meta.url)).replace(/\/$/,'')
const require=createRequire(root+'/frontend/package.json'), {chromium}=require('playwright')
const out=root+'/.impeccable/review/batch-22-32'
const browser=await chromium.launch({executablePath:'/usr/bin/google-chrome',headless:true,args:['--no-sandbox']})
const context=await browser.newContext({viewport:{width:1440,height:900},reducedMotion:'reduce'})
await context.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//,r=>r.fulfill({status:200,contentType:'text/css',body:''}))
const page=await context.newPage();page.setDefaultTimeout(10000)
const checks=[],accessibility=[],errors=[]
page.on('pageerror',e=>errors.push(e.message))
const ids={assistant:'subject-assistant-page',random:'subject-random-page',wrong:'subject-wrong-page',records:'subject-records-page',dashboard:'admin-dashboard-page',questions:'admin-questions-page',categories:'admin-categories-page',sets:'admin-sets-page',users:'admin-users-page',forbidden:'forbidden-page',missing:'not-found-page'}
const urls={assistant:'/subjects/3/assistant',random:'/subjects/3/practice',wrong:'/subjects/3/wrong-book',records:'/subjects/3/records',dashboard:'/admin/dashboard',questions:'/admin/questions',categories:'/admin/categories',sets:'/admin/question-sets',users:'/admin/users',forbidden:'/403',missing:'/__missing-page'}
const check=(name,pass,detail)=>{checks.push({name,pass:!!pass,...(detail===undefined?{}:{detail})});if(!pass)console.log('FAIL',name,JSON.stringify(detail))}
const frame=()=>page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))))
async function ready(screen){await page.getByTestId(ids[screen]).waitFor();await page.waitForFunction(()=>!document.querySelector('.el-skeleton'));await page.evaluate(()=>document.fonts.ready);await frame()}
async function open(screen){await page.goto('http://127.0.0.1:5185/__ui-preview?screen='+screen);await ready(screen)}
async function axe(name){await page.addScriptTag({path:require.resolve('axe-core/axe.min.js')});const violations=await page.evaluate(async()=>(await axe.run(document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21aa']}})).violations.map(v=>({id:v.id,impact:v.impact,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))})));accessibility.push({name,violations});check(name+' accessibility',!violations.length,violations)}
async function attempt(name,fn){try{await fn()}catch(error){check(name,false,error.stack);await page.keyboard.press('Escape').catch(()=>{})}}
try{
 for(const screen of Object.keys(ids)){
  await attempt(screen+' render',async()=>{
   await open(screen)
   for(const [name,width,height] of [['1024',1024,768],['1440',1440,900],['1920',1920,1080],['short',1024,600],['zoom200',720,450]]){
    await page.setViewportSize({width,height});await frame();await page.evaluate(()=>window.scrollTo(0,0))
    const bounds=await page.evaluate(()=>({scrollWidth:document.documentElement.scrollWidth,overflow:[...document.querySelectorAll('button,input,textarea,select,a')].filter(e=>{if(e.closest('.el-table'))return false;const r=e.getBoundingClientRect();return r.width>0&&r.height>0&&(r.right>innerWidth+2||r.left< -2)}).map(e=>({tag:e.tagName,text:(e.textContent||e.getAttribute('aria-label')||'').trim().slice(0,40)}))}))
    check(screen+' layout '+name,bounds.scrollWidth<=width+1&&!bounds.overflow.length,bounds)
    await page.screenshot({path:`${out}/${screen}-${name}.png`,fullPage:false})
   }
   await page.setViewportSize({width:1440,height:900});await frame()
   check(screen+' shared sidebar',await page.locator('.app-sidebar').count()===1)
   if(!['forbidden','missing'].includes(screen))check(screen+' semantic heading only',await page.locator('main h1').evaluateAll(es=>es.length===1&&es[0].getBoundingClientRect().width<=1))
   await axe(screen+' light')
   await page.getByRole('button',{name:'切换到夜间模式',exact:true}).click();await frame()
   await page.screenshot({path:`${out}/${screen}-dark.png`});await axe(screen+' dark')
  })
 }
 await attempt('assistant conversation flows',async()=>{
  await open('assistant');await page.getByRole('textbox',{name:'向 AI 助教提问'}).fill('网络层的作用是什么？');await page.getByRole('button',{name:'发送',exact:true}).click()
  await page.getByText('网络层负责路由与转发，传输层负责端到端通信。',{exact:false}).waitFor();check('assistant stream renders answer',true)
  check('assistant sources retain resource link',await page.locator('.source-card').count()===1)
  await page.getByRole('button',{name:'历史会话',exact:true}).click();await page.locator('.session-main').first().waitFor();await axe('assistant history')
  await page.getByRole('button',{name:'重命名会话',exact:true}).first().click();await page.getByRole('textbox',{name:'会话名称'}).fill('网络层复习');await page.getByRole('textbox',{name:'会话名称'}).press('Enter');await page.getByText('网络层复习',{exact:true}).waitFor();check('assistant session rename',true)
  await page.getByRole('button',{name:'新对话',exact:true}).click();await page.getByRole('button',{name:'历史会话',exact:true}).click();await page.locator('.session-main').first().click();await page.getByText('网络层负责路由和转发，传输层负责端到端通信。',{exact:false}).waitFor();check('assistant historical conversation loads',true)
  await page.getByRole('button',{name:'新对话',exact:true}).click();check('new chat clears thread',await page.locator('.turn').count()===0)
  await page.locator('input[type=file]').setInputFiles({name:'notes.txt',mimeType:'text/plain',buffer:Buffer.from('network layer notes')});await page.locator('.attach-name').waitFor();check('assistant attachment upload',await page.locator('.attach-name').innerText()==='notes.txt')
  await page.getByRole('button',{name:'移除附件',exact:true}).click();check('assistant attachment removal',await page.locator('.attach-chip').count()===0)
  await page.route('**/api/subjects/3/assistant/sessions',r=>r.fulfill({status:500,json:{code:50000,message:'示例：会话读取失败'}}));await page.getByRole('button',{name:'历史会话',exact:true}).click();await page.getByRole('button',{name:'重新加载',exact:true}).waitFor();check('assistant history failure is retryable',true);await page.unroute('**/api/subjects/3/assistant/sessions');await page.getByRole('button',{name:'重新加载',exact:true}).click();await page.locator('.session-main').first().waitFor();await page.keyboard.press('Escape')
  await page.route('**/api/subjects/3/assistant/ask',r=>r.fulfill({status:200,contentType:'text/event-stream',body:'event: error\ndata:示例：回答失败\n\nevent: done\ndata:\n\n'}));await page.getByRole('textbox',{name:'向 AI 助教提问'}).fill('错误恢复');await page.getByRole('button',{name:'发送',exact:true}).click();await page.getByRole('button',{name:'重试回答',exact:true}).waitFor();check('assistant answer exposes retry',true);await page.unroute('**/api/subjects/3/assistant/ask');await page.getByRole('button',{name:'重试回答',exact:true}).click();await page.getByText('网络层负责路由与转发，传输层负责端到端通信。',{exact:false}).waitFor();check('assistant retry recovers',true)
 })
 await attempt('random practice configuration',async()=>{
  await open('random');await page.getByRole('button',{name:'配置练习',exact:true}).first().click();await page.getByRole('dialog').waitFor();await page.getByLabel('自定义题量',{exact:true}).waitFor();await axe('random config light')
  await page.setViewportSize({width:720,height:450});await page.getByRole('button',{name:'开始练习',exact:true}).scrollIntoViewIfNeeded();await page.screenshot({path:out+'/random-config-zoom200.png'});check('random config action reachable',await page.getByRole('button',{name:'开始练习',exact:true}).evaluate(e=>e.getBoundingClientRect().bottom<=innerHeight))
  await page.getByRole('button',{name:'取消',exact:true}).click();check('random close restores trigger',await page.evaluate(()=>document.activeElement?.textContent?.includes('配置练习')))
  await page.setViewportSize({width:1440,height:900});await page.getByRole('button',{name:'配置练习',exact:true}).first().click();await page.getByLabel('自定义题量',{exact:true}).fill('7');await page.getByLabel('自定义题量',{exact:true}).press('Tab');await page.getByRole('button',{name:'开始练习',exact:true}).click();await page.waitForURL(url=>url.pathname==='/practice');check('random starts exact count and source',await page.evaluate(()=>{const s=JSON.parse(sessionStorage.getItem('ea_practice_session'));return s.questions.length===7&&s.source.subjectId===3&&s.source.setId===8}))
 })
 await attempt('subject history navigation',async()=>{
  await open('wrong');await page.getByRole('button',{name:'已解决',exact:true}).click();await page.locator('.history-list a').first().waitFor();await page.locator('.history-list a').first().click();await page.waitForURL(url=>url.pathname.includes('/wrong-book/set/8'));check('wrong route keeps resolved state',page.url().includes('/wrong-book/set/8')&&page.url().includes('resolved=1'))
  await open('records');await page.getByRole('searchbox',{name:'搜索套题'}).fill('密码学');check('records search filters actual groups',await page.locator('.history-list li').count()===1);await page.locator('.history-list a').first().click();await page.waitForURL(url=>url.pathname.includes('/records/set/9'));check('record link keeps subject and set',page.url().includes('/subjects/3/records/set/9'))
 })
 await attempt('category create edit delete',async()=>{
  await open('categories');await page.getByRole('button',{name:'新增科目',exact:true}).click();await page.getByRole('dialog').waitFor();await axe('category editor light');await page.getByLabel('分类名称',{exact:true}).fill('示例分类');await page.getByRole('button',{name:'保存',exact:true}).click();await page.getByRole('dialog').waitFor({state:'hidden'});await page.getByText('示例分类',{exact:true}).waitFor();check('category create updates tree',true)
  const row=page.locator('.el-table__row').filter({hasText:'示例分类'});await row.getByRole('button',{name:'编辑',exact:true}).click();await page.getByLabel('分类名称',{exact:true}).fill('示例分类已修改');await page.getByRole('button',{name:'保存',exact:true}).click();await page.getByRole('dialog').waitFor({state:'hidden'});await page.getByText('示例分类已修改',{exact:true}).waitFor();check('category edit persists',true)
  await page.locator('.el-table__row').filter({hasText:'示例分类已修改'}).getByRole('button',{name:'删除',exact:true}).click();await page.getByRole('button',{name:'取消',exact:true}).click();check('category delete cancellation preserves row',await page.getByText('示例分类已修改',{exact:true}).count()===1)
 })
 await attempt('question editor and imports',async()=>{
  await open('questions');await page.getByRole('button',{name:'新增题目',exact:true}).click();await page.getByRole('dialog').waitFor();await axe('question editor light')
  await page.setViewportSize({width:720,height:450});await page.getByRole('button',{name:'保存',exact:true}).scrollIntoViewIfNeeded();await page.screenshot({path:out+'/question-editor-zoom200.png'});check('question drawer footer reachable',await page.getByRole('button',{name:'保存',exact:true}).evaluate(e=>e.getBoundingClientRect().bottom<=innerHeight));await page.getByRole('button',{name:'取消',exact:true}).click()
  await page.setViewportSize({width:1440,height:900});const row=page.locator('.el-table__row').first();await row.getByRole('button',{name:'编辑',exact:true}).click();await page.getByLabel('题干',{exact:true}).fill('示例：修改后的网络层问题');await page.getByRole('button',{name:'保存',exact:true}).click();await page.getByRole('dialog').waitFor({state:'hidden'});await page.getByText('示例：修改后的网络层问题',{exact:true}).waitFor();check('question edit saves and refreshes list',true)
  const [download]=await Promise.all([page.waitForEvent('download'),page.getByRole('button',{name:'导出',exact:true}).click()]);check('question export triggers protected download',download.suggestedFilename().endsWith('.xlsx'))
  await page.getByRole('button',{name:'导入 Excel',exact:true}).click();await page.getByRole('dialog').waitFor();await page.getByRole('dialog').getByRole('combobox').focus();await page.getByRole('dialog').getByRole('combobox').press('ArrowDown');await page.getByRole('listbox').getByRole('option').first().click();await page.locator('input[type=file]').setInputFiles({name:'questions.xlsx',mimeType:'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',buffer:Buffer.from('isolated preview import')});await page.getByRole('dialog',{name:'Excel 导入结果'}).waitFor();await page.getByRole('dialog',{name:'导入题目到套题'}).waitFor({state:'hidden'});check('import retains success failure and row errors',await page.getByRole('dialog',{name:'Excel 导入结果'}).innerText().then(t=>t.includes('2')&&t.includes('1')&&t.includes('答案为空')));await axe('import result light');await page.getByRole('button',{name:'知道了',exact:true}).click()
 })
 await attempt('set administration',async()=>{
  await open('sets');const row=page.locator('.el-table__row').first();await row.getByRole('button',{name:'重命名',exact:true}).click();await page.getByRole('dialog').getByRole('textbox').fill('示例套题已重命名');await page.getByRole('button',{name:'保存',exact:true}).click();await page.getByText('示例套题已重命名',{exact:true}).waitFor();check('set rename persists',true)
  await page.locator('.el-table__row').first().getByRole('button',{name:'删除',exact:true}).click();await page.getByRole('dialog',{name:'删除套题'}).waitFor();check('set delete questions defaults off',!await page.getByRole('checkbox').isChecked());await axe('set delete confirmation');await page.getByRole('button',{name:'取消',exact:true}).click();check('set delete cancellation preserves row',await page.getByText('示例套题已重命名',{exact:true}).count()===1)
 })
 await attempt('user administration',async()=>{
  await open('users');await page.getByRole('combobox',{name:'调整 student 的角色'}).focus();await page.getByRole('combobox',{name:'调整 student 的角色'}).press('ArrowDown');await page.getByRole('option',{name:'管理员',exact:true}).click();await page.getByRole('button',{name:'取消',exact:true}).click();check('user role cancellation preserves role',await page.getByRole('combobox',{name:'调整 student 的角色'}).evaluate(e=>e.closest('.el-select').textContent.includes('普通用户')))
  await page.locator('.el-table__row').first().locator('.el-switch').click();await page.getByRole('button',{name:'取消',exact:true}).click();check('status cancellation preserves user',await page.getByRole('switch',{name:'student 账号状态'}).isChecked())
  await page.locator('.el-table__row').first().getByRole('button',{name:'重置密码',exact:true}).click();await page.getByRole('button',{name:'取消',exact:true}).click();check('password reset retains confirmation boundary',true)
 })
 await attempt('dark form controls',async()=>{
  await open('questions');await page.getByRole('button',{name:'切换到夜间模式',exact:true}).click();await page.getByRole('button',{name:'新增题目',exact:true}).click();await page.getByRole('dialog').waitFor();await axe('question editor dark');await page.getByRole('dialog').getByText('简答大题',{exact:true}).click();check('essay editor exposes reference answer',await page.getByLabel('参考答案',{exact:true}).isVisible());await page.getByRole('dialog').getByText('判断题',{exact:true}).click();check('judge editor exposes true false controls',await page.getByRole('dialog').getByText('正确（T）',{exact:true}).isVisible());await page.screenshot({path:out+'/question-editor-dark.png'});await page.getByRole('button',{name:'取消',exact:true}).click()
  await open('categories');await page.getByRole('button',{name:'切换到夜间模式',exact:true}).click();await page.getByRole('button',{name:'新增科目',exact:true}).click();await page.getByRole('dialog').waitFor();await axe('category editor dark');await page.getByRole('button',{name:'取消',exact:true}).click()
  await open('users');await page.getByRole('button',{name:'切换到夜间模式',exact:true}).click();await page.getByRole('combobox',{name:'调整 student 的角色'}).focus();await page.getByRole('combobox',{name:'调整 student 的角色'}).press('ArrowDown');await page.getByRole('option',{name:'管理员',exact:true}).waitFor();await axe('user role dropdown dark');await page.keyboard.press('Escape')
 })
 await attempt('guest error pages',async()=>{await open('missing');await page.evaluate(()=>{sessionStorage.removeItem('ea_access_token');sessionStorage.removeItem('ea_user')});await page.reload();await page.getByTestId('not-found-page').waitFor();check('guest error page retains public header',await page.locator('.entry-header').count()===1&&await page.locator('.app-sidebar').count()===0);await axe('guest 404')})
 for(const [screen,api] of [['dashboard','**/api/admin/stats/overview'],['questions','**/api/admin/questions?*'],['categories','**/api/categories'],['sets','**/api/admin/question-sets'],['users','**/api/admin/users?*'],['wrong','**/api/study/wrong-questions/sets?*'],['records','**/api/study/records/sets?*'],['random','**/api/subjects/3/question-sets']]){
  await attempt(screen+' error recovery',async()=>{await page.route(api,r=>r.fulfill({status:500,json:{code:50000,message:'示例：读取失败'}}));await page.goto('http://127.0.0.1:5185/__ui-preview?screen='+screen);await page.getByRole('button',{name:'重新加载',exact:true}).waitFor();check(screen+' request failure explicit',true);await page.unroute(api);await page.getByRole('button',{name:'重新加载',exact:true}).click();await ready(screen);check(screen+' retry recovers',true)})
 }
 await attempt('error recovery actions',async()=>{await open('missing');await page.getByRole('button',{name:'学科中心',exact:true}).click();await page.waitForURL('**/subjects');check('404 subjects action works',true);await open('forbidden');await page.getByRole('button',{name:'回到首页',exact:true}).click();await page.waitForURL('**/admin/dashboard');check('403 home respects current role',true)})
 check('no uncaught runtime errors',errors.length===0,errors)
}finally{const report={checks,accessibility,errors,passed:checks.filter(c=>c.pass).length,failed:checks.filter(c=>!c.pass).length};await fs.writeFile(out+'/report.json',JSON.stringify(report,null,2));console.log(JSON.stringify({passed:report.passed,failed:report.failed,errors}));await browser.close()}
