// Runs only against a local, disposable demo. Creates one random reviewer and synthetic records.
const {chromium}=require('playwright')
const assert=require('node:assert/strict')
const {randomBytes}=require('node:crypto')
const port=process.env.KH_UI_PORT
assert(process.env.KH_TEST_DB==='ephemeral' && /^\d{4,5}$/.test(port) &&
  Number(port)!==8186 && Number(port)<=65535, 'Use a dedicated ephemeral port')
const url='http://127.0.0.1:'+port
const reviewer='qc'+randomBytes(5).toString('hex')
const password=randomBytes(18).toString('hex')
const errors=[]
async function login(browser,user){
  const p=await browser.newPage({viewport:{width:1440,height:960}})
  p.on('pageerror',e=>errors.push(e.message))
  p.setDefaultTimeout(8000)
  await p.goto(url)
  await p.waitForSelector('[data-role=admin]')
  if(user===reviewer){
    await p.fill('.login [name=username]',user)
    await p.fill('.login [name=password]',password)
    await p.click('.login form .primary')
  }else await p.click('[data-role='+user+']')
  await p.waitForSelector('.dash')
  return p
}
async function createReviewer(p){
  await p.click('[data-nav=accounts]')
  await p.click('[data-add=accounts]')
  await p.fill('#editor [name=username]',reviewer)
  await p.selectOption('#editor [name=role]','ADMIN')
  await p.fill('#editor [name=password]',password)
  await p.fill('#editor [name=confirm]',password)
  p.once('dialog',async d=>{if(d.type()==='confirm' && d.message().includes(reviewer))await d.accept();else await d.dismiss()})
  await p.click('#editor .primary')
  await p.waitForSelector('main [data-user='+reviewer+']')
}
async function openRegister(p){
  await p.click('[data-nav=governance]')
  await p.waitForSelector('#gov-create')
  return Number(await p.inputValue('#scope'))
}
async function request(p,endpoint,body){
  return p.evaluate(async ([endpoint,body])=>{
    const token=await (await fetch('/api/session')).json()
    const options=body?{method:'POST',body:JSON.stringify(body),headers:{'Content-Type':'application/json','X-CSRF-TOKEN':token.csrf}}:{}
    const r=await fetch('/api/governance'+endpoint,options)
    return {status:r.status,data:r.ok?await r.json():null}
  },[endpoint,body])
}
async function brief(browser){
  const admin=await login(browser,'admin')
  await createReviewer(admin)
  const peer=await login(browser,reviewer)
  console.log('PASS two separate admin sessions created via UI')
  return {admin,peer}
}
const proposal={purpose:'Rà soát lịch triển khai',tool:'Công cụ mẫu 1.2',risk:'HIGH',dataClass:'INTERNAL',
  owner:'Nhóm thử nghiệm',criteria:'Đúng giờ',evidence:'Hồ sơ 1 & 2',reference:'QC-01'}
async function send(p,idx){
  const title='QC '+reviewer+' <'+idx+'>'
  await p.click('#gov-create')
  assert(await p.locator('#gov-editor option[value=RESTRICTED]').evaluate(o=>o.matches(':disabled')))
  for(const [key,value] of Object.entries({...proposal,title})){
    const field=p.locator('#gov-editor [name='+key+']')
    if(['risk','dataClass'].includes(key)) await field.selectOption(value)
    else await field.fill(value)
  }
  const saved=p.waitForResponse(r=>r.url()===url+'/api/governance' && r.request().method()==='POST')
  await p.click('#gov-editor .primary')
  const response=await saved
  assert.equal(response.status(),201)
  const item=await response.json()
  assert.equal(item.status,'PENDING')
  assert.equal(item.title,title)
  await p.waitForSelector('dialog',{state:'hidden'})
  return item
}
const row=item=>'[data-gov-id="'+item.id+'"]'
const details={note:'Đối chiếu tiêu chí',evidence:'QC-02',humanChecked:true,criteriaMet:true,dataChecked:true}
async function decide(p,item,decision){
  await p.click(row(item))
  await p.click('[data-decision='+decision+']')
  await p.fill('#gov-editor [name=note]',details.note)
  await p.fill('#gov-editor [name=evidence]',details.evidence)
  if(decision==='APPROVED'){
    assert.equal(await p.locator('#gov-editor input:invalid').count(),3)
    for(const key of ['criteriaMet','dataChecked','humanChecked'])await p.check('#gov-editor [name='+key+']')
  }
  const saved=p.waitForResponse('**/api/governance/'+item.id+'/review')
  await p.click('#gov-editor .primary')
  assert.equal((await saved).status(),200)
  await p.waitForSelector(row(item)+' .gov-'+decision)
}
async function run(browser){
  const {admin,peer}=await brief(browser)
  const projectId=await openRegister(admin)
  const first=await send(admin,1), second=await send(admin,2)
  assert.equal(Number(first.projectId),projectId)
  await admin.fill('#gov-find',first.title)
  assert.equal(await admin.locator('[data-gov-id]').count(),1)
  await admin.selectOption('#gov-risk','LOW')
  assert.equal(await admin.locator('[data-gov-id]').count(),0)
  await admin.click('#gov-reset')
  await admin.click(row(first))
  assert((await admin.innerText('.gov-detail')).includes(proposal.evidence))
  assert.equal(await admin.locator('.gov-detail [data-decision]').count(),0)
  await admin.keyboard.press('Escape')
  const path='/'+first.id+'/review'
  const payload={...details,version:first.version,decision:'APPROVED'}
  assert.equal((await request(admin,path,payload)).status,403)
  console.log('PASS evidence, filters, restricted data option, self-approval denied in UI and API')
  assert.equal(await openRegister(peer),projectId)
  await decide(peer,first,'APPROVED')
  assert.equal((await request(peer,path,payload)).status,409)
  await decide(peer,second,'REJECTED')
  await admin.reload()
  await admin.waitForSelector(row(first)+' .gov-APPROVED')
  await decide(admin,first,'SUSPENDED')
  await admin.reload()
  await admin.waitForSelector(row(second)+' .gov-REJECTED')
  await admin.selectOption('#gov-status','SUSPENDED')
  await admin.waitForSelector(row(first)+' .gov-SUSPENDED')
  assert.equal(await admin.locator(row(second)).count(),0)
  for(const [width,height] of [[1440,960],[360,800],[680,385]]){
    await admin.setViewportSize({width,height})
    await admin.click(row(first))
    assert.equal(await admin.locator('.gov-history li').count(),2)
    const history=await admin.innerText('.gov-history')
    assert(history.includes(reviewer) && history.includes('admin') && history.includes(details.evidence))
    assert.equal(await admin.locator('.gov-detail [data-decision]').count(),0)
    for(const sel of ['html','#popup'])assert(await admin.locator(sel).evaluate(e=>e.scrollWidth<=e.clientWidth+1),sel+' overflow at '+width)
    await admin.keyboard.press('Escape')
  }
  console.log('PASS approval, stale 409, rejection, suspension, evidence and history after reload on three viewport sizes')
  for(const role of ['member','viewer']){
    const p=await login(browser,role)
    assert.equal(await p.locator('[data-nav=governance]').count(),0)
    assert.equal((await request(p,'?projectId='+projectId)).status,403)
    await p.goto(url+'/#governance/'+projectId)
    await p.waitForFunction(()=>location.hash.startsWith('#governance'))
    await p.waitForSelector('.dash')
    assert.equal(await p.locator('#gov').count(),0)
  }
  assert.deepEqual(errors,[])
  console.log('PASS member and viewer denied')
}
async function main(){
  const browser=await chromium.launch({channel:'chrome'})
  try{await run(browser)}finally{await browser.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1})
