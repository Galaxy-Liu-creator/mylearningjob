import { createRequire } from 'node:module';
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
const here=path.dirname(fileURLToPath(import.meta.url));
const require=createRequire('/home/liuhan/StudyDir/MyLearningProgram/Learning/frontend/package.json');
const {chromium}=require('@playwright/test');
import http from 'node:http';
const server=http.createServer(async(req,res)=>{try{const html=await fs.readFile(path.join(here,'index.html'));res.writeHead(200,{'Content-Type':'text/html; charset=utf-8'});res.end(html)}catch(error){res.writeHead(500);res.end(String(error))}});
await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(8769,'127.0.0.1',resolve)});
server.unref();
const browser=await chromium.launch({executablePath:'/opt/google/chrome/chrome',headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});
const page=await browser.newPage({viewport:{width:1440,height:900},deviceScaleFactor:1});
const errors=[];page.on('pageerror',e=>errors.push(e.message));
await fs.mkdir(path.join(here,'screenshots'),{recursive:true});
const results=[];
const base='http://127.0.0.1:8769/index.html?capture=1';
for(const [w,h] of [[1024,768],[1440,900],[1920,1080],[1280,640]]){
 await page.setViewportSize({width:w,height:h});
 for(const screen of ['security','preference','categories','edit']){
  await page.goto(`${base}&screen=${screen}#${screen}`,{waitUntil:'networkidle'});
  await page.locator(`#${screen}:not([hidden])`).waitFor({state:'visible'});
  await page.evaluate(()=>document.fonts.ready);
  await page.evaluate(()=>new Promise(resolve=>{window.scrollTo(0,0);requestAnimationFrame(()=>requestAnimationFrame(resolve))}));
  const activeLabel=await page.locator('.side a.on').innerText();
  const expected={security:'账号与安全',preference:'偏好设置',categories:'分类管理',edit:'分类管理'}[screen];
  if(activeLabel.trim()!==expected)throw new Error('Wrong menu active: '+activeLabel);
  const r=await page.evaluate(()=>{
   const s=document.querySelector('.screen:not([hidden])');const b=s.querySelector('.workbench').getBoundingClientRect();
   const panes=[...s.querySelectorAll('.directory-pane,.detail-pane')].map(e=>{const r=e.getBoundingClientRect();return {top:r.top,height:r.height,bottom:r.bottom,width:r.width}});
   const visible=e=>Boolean(e.getClientRects().length);
   const overflow=[...s.querySelectorAll('*')].filter(visible).filter(e=>{const r=e.getBoundingClientRect();return r.left<0||r.right>innerWidth+1}).map(e=>e.tagName+'.'+e.className).slice(0,15);
   const side=document.querySelector('.side').getBoundingClientRect(), head=document.querySelector('.topbar').getBoundingClientRect(), style=getComputedStyle(s.querySelector('.workbench'));
   return {joined:{sideRight:side.right,workspaceLeft:b.left,headerBottom:head.bottom,workspaceTop:b.top,workspaceRight:b.right,viewportRight:innerWidth,sideHeight:side.height,workspaceHeight:b.height,radius:style.borderRadius,shadow:style.boxShadow,border:style.borderWidth},scrollWidth:document.documentElement.scrollWidth,innerWidth,docHeight:document.documentElement.scrollHeight,workbench:{top:b.top,bottom:b.bottom,height:b.height,width:b.width},panes,overflow,pageTitle:s.querySelector('h1').getBoundingClientRect().height};
  });
  if(screen==='security'){
   r.security = await page.evaluate(()=>{
    const rect=s=>{const r=document.querySelector(s).getBoundingClientRect();return {left:r.left,right:r.right,top:r.top,bottom:r.bottom}};
    return {password:rect('#security .password-area'),policy:rect('#security .password-guidance'),email:rect('#security .email-binding'),logs:rect('#security .login-area'),verticalRule:getComputedStyle(document.querySelector('.password-guidance')).borderLeftWidth,horizontalRule:getComputedStyle(document.querySelector('.email-binding')).borderTopWidth};
   });
   if(r.security.email.top < Math.max(r.security.password.bottom,r.security.policy.bottom)-1)throw new Error('Email not below password/policy');
   if(r.security.email.bottom>r.security.logs.top+1)throw new Error('Email not before login logs');
   if(r.security.horizontalRule!=='1px'||r.security.verticalRule!=='1px')throw new Error('Missing requested dividers');
  }
  if(screen==='preference'){
   r.preview=await page.evaluate(()=>{const p=document.querySelector('.reading-float'),s=getComputedStyle(p),r=p.getBoundingClientRect(),a=p.parentElement.getBoundingClientRect();return {radius:s.borderRadius,shadow:s.boxShadow,leftGap:r.left-a.left,rightGap:a.right-r.right,topGap:r.top-a.top}});
   if(await page.locator('#preference .frame-corner').count()!==4)throw new Error('Missing frame corners');
   if(await page.locator('#preference .frame-crest').count()!==1)throw new Error('Missing frame crest');
   if(r.preview.radius==='0px'||r.preview.shadow==='none'||r.preview.leftGap<12||r.preview.rightGap<12)throw new Error('Preview not floating');
  }
  results.push({w,h,screen,...r});
  if(r.scrollWidth>w||r.overflow.length)throw new Error('OVERFLOW '+w+' '+screen+' '+r.overflow);
  if(Math.abs(r.joined.sideRight-r.joined.workspaceLeft)>1 || Math.abs(r.joined.headerBottom-r.joined.workspaceTop)>1 || Math.abs(r.joined.workspaceRight-w)>1)throw new Error('Not joined to sidebar/header '+screen);
  if(r.joined.radius!=='0px'||r.joined.shadow!=='none'||r.joined.border!=='0px')throw new Error('Card container remains '+screen);
  if(Math.abs(r.joined.sideHeight-r.joined.workspaceHeight)>1)throw new Error('Sidebar/content heights differ '+screen);
  if(r.panes.length&&Math.abs(r.panes[0].height-r.panes[1].height)>1)throw new Error('Unequal panes '+screen);
  if(h!==640)await page.screenshot({path:path.join(here,'screenshots',`${screen}-${w}.png`),fullPage:true});
 }
}
// Real browser interaction checks, all changes remain local to the design artifact.
await page.setViewportSize({width:1440,height:900});
await page.goto('http://127.0.0.1:8769/index.html');
await page.locator('.side [data-screen="preference"]').click();
await page.locator('[data-group="字号"][data-value="特大"]').click();
if(await page.locator('#preview-scale').textContent()!=='120%')throw new Error('Font preview');
await page.locator('.theme-choice[data-theme="dark"]').click();
if(!await page.locator('html').evaluate(e=>e.classList.contains('dark')))throw new Error('Theme');
await page.evaluate(()=>document.documentElement.classList.add('capture'));
await page.locator('[data-group="字号"][data-value="标准"]').click();
await page.screenshot({path:path.join(here,'screenshots','preference-dark-1440.png'),fullPage:true});
const cardRect=await page.locator('.reading-float').boundingBox();
await page.screenshot({path:path.join(here,'screenshots','reading-card-dark-detail.png'),clip:{x:cardRect.x-14,y:cardRect.y-14,width:cardRect.width+28,height:cardRect.height+28}});
await page.locator('[data-action="toggle-theme"]').click();
await page.screenshot({path:path.join(here,'screenshots','reading-card-light-detail.png'),clip:{x:cardRect.x-14,y:cardRect.y-14,width:cardRect.width+28,height:cardRect.height+28}});
await page.locator('[data-action="toggle-theme"]').click();
await page.locator('[data-action="toggle-theme"]').click();
await page.locator('.side [data-screen="categories"]').click();
await page.locator('#categories .tree-search').fill('英语');
if(await page.locator('#categories .course-group').isVisible())throw new Error('Filter');
await page.locator('#categories .tree-search').fill('');
await page.locator('#categories .chapter-name').click();
if(!await page.locator('#edit').isVisible())throw new Error('Edit');
await page.locator('#edit [data-action="delete-category"]').click();
if(!await page.locator('dialog').isVisible())throw new Error('Dialog');
await page.locator('dialog button').click();
await page.locator('.side [data-screen="security"]').click();
await page.locator('[data-action="bind"]').click();
if(!await page.locator('#bind-email').isVisible())throw new Error('Binding');
await page.locator('[data-action="cancel-bind"]').click();
await page.locator('#new-pwd').fill('Design_Example#17');
if(!await page.locator('#strength').isVisible())throw new Error('Strength display');
await page.locator('#new-pwd').fill('');
await page.locator('#new-pwd').blur();
if(await page.locator('#strength').isVisible())throw new Error('Strength hide');
await page.screenshot({path:path.join(here,'screenshots','security-1440.png'),fullPage:true});
// CSS zoom: page controls must remain reachable, no document horizontal overflow.
for(const z of [0.8,1.25]){
 await page.locator('.side [data-screen="categories"]').click();
 await page.evaluate(z=>document.documentElement.style.zoom=z,z);
 const metrics=await page.evaluate(()=>({sw:document.documentElement.scrollWidth,w:document.documentElement.clientWidth,zoom:document.documentElement.style.zoom}));
 results.push({zoom:z,screen:'categories',...metrics});
 await page.screenshot({path:path.join(here,'screenshots',`categories-zoom-${z}.png`),fullPage:true});
}
await fs.writeFile(path.join(here,'verification.json'),JSON.stringify({errors,results,interactions:['sidebar navigation','font preview','light/dark','tree filtering','edit selection','safe delete dialog','binding expand/cancel'],note:'Design-only synthetic login times. No application or backend API used.'},null,2));
console.log(JSON.stringify({errors,checked:results.length,screenshots:path.join(here,'screenshots'),results},null,2));
await browser.close();
await new Promise(resolve=>server.close(resolve));
if(errors.length)process.exitCode=1;
