import {createRequire} from 'node:module'
import fs from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
const root=fileURLToPath(new URL('../../../',import.meta.url)).replace(/\/$/,'')
const require=createRequire(root+'/frontend/package.json'),{chromium}=require('playwright')
const browser=await chromium.launch({executablePath:'/usr/bin/google-chrome',headless:true,args:['--no-sandbox']})
const page=await browser.newPage({viewport:{width:1440,height:900}})
let count=0
try{
 await page.route('**/api/admin/stats/overview',r=>r.fulfill({json:{code:200,data:{userCount:2,questionCount:count,todayActiveUsers:0,todayAnswerCount:0,totalAnswerCount:0,accuracy:0}}}))
 await page.clock.install();await page.goto('http://127.0.0.1:5186/__ui-preview?screen=dashboard');await page.locator('.metric-chart canvas').first().waitFor()
 await page.evaluate(async()=>{const {default:e}=await import('/src/utils/echarts.ts');window.zeroChart=e.getInstanceByDom(document.querySelectorAll('.metric-chart .echart')[1])})
 count=2;await page.clock.fastForward(60_000);await page.locator('.metric-chart').nth(1).getByText('2题',{exact:true}).waitFor()
 const report=await page.evaluate(async()=>{const {default:e}=await import('/src/utils/echarts.ts'),c=e.getInstanceByDom(document.querySelectorAll('.metric-chart .echart')[1]);return {sameInstance:c===window.zeroChart,autoRange:c.getOption().xAxis[0].max===null,value:c.getOption().series[0].data[0],barEnd:c.convertToPixel({xAxisIndex:0},2),width:c.getWidth()}})
 report.pass=report.sameInstance&&report.autoRange&&report.value===2&&report.barEnd<=report.width
 await fs.writeFile(root+'/.impeccable/review/auto-refresh/zero-range.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));if(!report.pass)process.exitCode=1
}finally{await browser.close()}
