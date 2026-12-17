const {chromium}=require('playwright')
const assert=require('node:assert/strict')
const port=process.env.KH_UI_PORT||'8189'
if(!/^\d+$/.test(port)) throw Error('Invalid local port')
const url='http://127.0.0.1:'+port
const screenshots=process.env.KH_CAPTURE==='yes'
const mutate=process.env.KH_TEST_DB==='ephemeral'
async function run(){
const browser=await chromium.launch({channel:'chrome'})
try{
const p=await browser.newPage({viewport:{width:1440,height:960},reducedMotion:'reduce'})
p.setDefaultTimeout(6000)
const errors=[]
p.on('pageerror',e=>errors.push(e.message))
p.on('dialog',d=>d.accept())
const capture=async name=>{
 if(screenshots){
  await p.mouse.move(0,0)
  await p.screenshot({path:'docs/'+name+'.png'})
 }
}
await p.goto(url)
await p.waitForSelector('[data-role=admin]')
await capture('dang-nhap')
await p.click('[data-role=admin]')
await p.waitForSelector('.dash')
const pages={home:'.dash',projects:'.cards',tasks:'.op-board',plans:'#pl-table table',pm:'.pm-row',people:'.op-view table',risks:'.op-view table',costs:'.op-view table',report:'.r-paper',events:'.event',accounts:'main button[data-act=account]'}
const route=async k=>{
 await p.goto(url+'/#'+k)
 await p.waitForSelector(pages[k])
 assert.equal(await p.locator('[data-nav="'+k+'"]').getAttribute('class'),'active')
}
for(const [w,h] of [[1440,960],[360,800],[680,385]]){
 await p.setViewportSize({width:w,height:h})
 for(const k of Object.keys(pages)){
  await route(k)
  if(k==='plans')await p.waitForSelector('.ch-head')
  assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),k+': overflow')
  if(w===1440){
   const shot={home:'tong-quan',tasks:'cong-viec',plans:'ke-hoach',pm:'ho-so',people:'nhan-su',risks:'rui-ro',costs:'chi-phi',report:'bao-cao-tuan'}[k]
   if(shot)await capture(shot)
  }
  if(w===360&&k==='home')await capture('di-dong')
 }
 console.log('validated',w,h,Object.keys(pages).length)
}
await p.setViewportSize({width:1440,height:960})
if(mutate){
 await route('plans')
 await p.locator('#pl-links summary').click()
 await p.fill('#pl-add [name=lag]','3')
 await p.click('#pl-add button')
 await p.waitForSelector('[data-unlink]')
 await p.locator('.pl-controls details').first().locator('summary').click()
 await p.fill('#pl-capture input','Nghiệm thu '+Date.now())
 await p.click('#pl-capture button')
 await p.waitForSelector('#pl-version')
 await p.selectOption('#pl-filter','critical')
 assert.ok(await p.locator('.pl-critical').count())
 await p.click('#pl-links summary')
 await p.click('[data-unlink]')
 await p.waitForSelector('[data-unlink]',{state:'detached'})
 await route('costs')
 await p.click('[data-act=lock]')
 await p.fill('dialog input[name=month]','2024-02')
 await p.click('dialog button.primary')
 await p.waitForSelector('dialog',{state:'hidden'})
 console.log('link, snapshot, critical filter, unlink, period closure passed')
}
await p.click('[data-act=logout]')
await p.waitForSelector('[data-role=viewer]')
for (const role of ['viewer','member']) {
 await p.click('[data-role='+role+']')
 await p.waitForSelector('.dash')
 assert.equal(await p.locator('[data-nav=costs],[data-nav=events],[data-nav=accounts]').count(),0)
 await route('plans')
 assert.equal(await p.locator('#pl-capture,#pl-add').count(),0)
 await route('report')
 assert.ok(!(await p.locator('.r-paper').innerText()).includes('₫'))
 await p.click('[data-act=logout]')
 await p.waitForSelector('[data-role=viewer]')
}
assert.deepEqual(errors,[])
console.log('role checks passed')
}finally{await browser.close()}
}
run().catch(e=>{console.error(e);process.exitCode=1})
