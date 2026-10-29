import {createRequire} from 'node:module'
import {fileURLToPath} from 'node:url'
import fs from 'node:fs/promises'
const root=fileURLToPath(new URL('../../../',import.meta.url)).replace(/\/$/,''),require=createRequire(root+'/frontend/package.json'),{chromium}=require('playwright')
const browser=await chromium.launch({executablePath:'/usr/bin/google-chrome',headless:true,args:['--no-sandbox']})
const context=await browser.newContext({viewport:{width:1440,height:900},reducedMotion:'reduce'})
await context.route(/https:\/\/fonts\.(googleapis|gstatic)\.com\//,r=>r.fulfill({status:200,contentType:'text/css',body:''}))
const page=await context.newPage(),checks=[]
function luminance(css){const rgb=css.match(/[\d.]+/g).slice(0,3).map(Number).map(v=>{v/=255;return v<=.04045?v/12.92:((v+.055)/1.055)**2.4});return rgb[0]*.2126+rgb[1]*.7152+rgb[2]*.0722}
for(const theme of ['light','dark']){
 await page.goto('http://127.0.0.1:5188/__ui-preview?screen=practice');await page.getByTestId('practice-page').waitFor()
 if(theme==='dark')await page.getByRole('button',{name:'切换到夜间模式',exact:true}).click()
 await page.getByRole('button',{name:'标记复查',exact:true}).click()
 const style=await page.locator('.palette-cell[data-question-index="0"]').evaluate(e=>({color:getComputedStyle(e).color,background:getComputedStyle(e).backgroundColor,flag:getComputedStyle(e.querySelector('.palette-mark')).color,outline:getComputedStyle(e).outlineColor}))
 const a=luminance(style.color),b=luminance(style.background),contrast=(Math.max(a,b)+.05)/(Math.min(a,b)+.05)
 checks.push({name:theme+' current marked text uses red',pass:style.color===style.flag,style})
 checks.push({name:theme+' marked text contrast',pass:contrast>=4.5,contrast})
 await page.screenshot({path:`${root}/.impeccable/review/navigation-feedback/markers-${theme}.png`})
}
await browser.close();await fs.writeFile(root+'/.impeccable/review/navigation-feedback/marked-contrast.json',JSON.stringify({checks},null,2));console.log(JSON.stringify(checks));if(checks.some(c=>!c.pass))process.exitCode=1
