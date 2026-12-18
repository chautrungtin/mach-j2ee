// KH_TEST_DB=ephemeral KH_UI_PORT=<isolated demo port> node checks/motion.cjs
const assert = require('node:assert/strict')
const {chromium} = require('playwright')
const port = process.env.KH_UI_PORT
assert(process.env.KH_TEST_DB === 'ephemeral' && /^\d{4,5}$/.test(port)
  && Number(port) !== 8186 && Number(port) <= 65535, 'Use an isolated demo instance')
const url = 'http://127.0.0.1:' + port

async function suite(browser, reducedMotion) {
  const desktop = {width: 1440, height: 960}
  const p = await browser.newPage({viewport: desktop, reducedMotion})
  p.setDefaultTimeout(6500)
  const issues = []
  p.on('pageerror', error => issues.push(error.message))
  p.on('response', r => { if (r.status() >= 400) issues.push(r.status()+' '+r.url()) })
  await p.addInitScript(() => {
    const motions = new Set()
    window.motionAudit = {motions, overflow: 0}
    for (const event of ['animationstart','transitionrun']) {
      document.addEventListener(event, e => motions.add(e.animationName || e.propertyName), true)
    }
    function sample(){
      const root = document.documentElement
      if (root) window.motionAudit.overflow = Math.max(window.motionAudit.overflow,root.scrollWidth-innerWidth)
      for (const a of document.getAnimations()) {
        if (a.playState === 'running' && a.effect?.getComputedTiming().duration > 1)
          motions.add(a.animationName || a.transitionProperty || 'script')
      }
      requestAnimationFrame(sample)
    }
    requestAnimationFrame(sample)
  })
  const tick = () => p.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => done()))))
  const focus = selector => p.waitForFunction(s => document.activeElement?.matches(s),selector)
  const route = async (id, content) => {
    await p.locator('nav a[data-nav="'+id+'"][aria-current=page]').waitFor({state:'attached'})
    await p.locator(content).first().waitFor()
    assert.equal(await p.locator('nav [aria-current=page]').count(),1)
    assert.equal(await p.locator('main[aria-busy=true]').count(),0)
  }
  const key = k => p.keyboard.press(k)
  await p.goto(url)
  let logins=0, reads=0
  p.on('request', r => {
    if (r.url() === url+'/login') logins++
    if (r.url() === url+'/api/data') reads++
  })
  let allowLogin
  const loginGate = new Promise(resolve=>{allowLogin=resolve})
  await p.route('**/login', async r=>{await loginGate; await r.continue()},{times:1})
  try {
    await p.locator('[data-role=admin]').press('Enter')
    await p.locator('form[aria-busy=true]').waitFor()
    assert.equal(await p.locator('form button:enabled').count(),0)
    await p.locator('form').evaluate(form=>form.requestSubmit())
    await tick()
  } finally { allowLogin() }
  await route('home','.dash')
  assert.equal(logins,1)
  assert.equal(reads,1)
  const refresh = 'header [data-act=refresh]'
  let unlock
  const refreshGate = new Promise(resolve=>{unlock=resolve})
  await p.route('**/api/data', async r=>{await refreshGate; await r.continue()},{times:1})
  try {
    await p.locator(refresh).press('Enter')
    await key('Enter')
    await focus(refresh+'[aria-disabled=true][aria-busy=true]')
    await tick()
  } finally { unlock() }
  await focus(refresh+':not([aria-disabled]):not([aria-busy])')
  assert.equal(reads,2)
  const search = 'header [data-act=search]'
  await p.locator(search).focus()
  for (const open of ['Control+k','Enter','Meta+k']) {
    await key(open)
    await focus('dialog[open] #query')
    await tick()
    await key('Tab')
    assert(await p.locator('dialog[open] :focus').count())
    await key('Escape')
    await focus(search)
    assert.equal(await p.locator('dialog[open]').count(),0)
  }
  // Hold a real response while navigating away, then deliver it after a later route wins.
  let release
  const gate = new Promise(resolve => {release=resolve})
  await p.route('**/api/accounts',async r => {await gate; await r.continue()},{times:1})
  const started = p.waitForRequest('**/api/accounts')
  const completed = p.waitForResponse('**/api/accounts')
  await p.locator('nav [data-nav=accounts]').press('Enter')
  await started
  try {
    for (const id of ['tasks','plans','home','projects'])
      await p.locator('nav [data-nav="'+id+'"]').press('Enter')
    await route('projects','.cards')
  } finally { release() }
  await (await completed).finished()
  await tick()
  await route('projects','.cards')
  assert.equal(await p.locator('main [data-act=account]').count(),0)
  const menu = 'header [data-act=menu]'
  for (const size of [{width:360,height:800},{width:680,height:385}]) {
    await p.setViewportSize(size)
    await p.waitForFunction(() => document.querySelector("aside").inert)
    await p.locator(menu).press('Enter')
    await focus('aside nav a.active')
    assert.equal(await p.locator(menu).getAttribute('aria-expanded'),'true')
    assert.equal(await p.locator('.workspace').evaluate(el => el.inert),true)
    await tick()
    await key('Escape')
    await focus(menu)
    assert.equal(await p.locator(menu).getAttribute('aria-expanded'),'false')
    assert.equal(await p.locator('aside').evaluate(el => el.inert),true)
    await key('Enter')
    await focus('aside nav a.active')
    await p.locator('nav [data-nav=home]').press('Enter')
    await route('home','.dash')
    await focus(menu)
    await tick()
    await key('Enter')
    await focus('aside nav a.active')
    await p.setViewportSize(desktop)
    await p.waitForFunction(() => !document.querySelector('.workspace').inert && !document.querySelector('aside').inert)
  }
  await tick()
  const audit = await p.evaluate(() => ({names:[...motionAudit.motions],overflow:motionAudit.overflow}))
  console.log(reducedMotion,audit)
  assert.deepEqual(issues,[])
  assert(audit.overflow <= 1,'Transient horizontal overflow: '+audit.overflow+'px')
  if (reducedMotion === 'reduce') assert.deepEqual(audit.names,[])
  else for (const name of ['dialog-in','shade-in','working','gold-sweep']) assert(audit.names.includes(name),name)
  await p.close()
}
async function main(){
  const browser = await chromium.launch({channel:'chrome'})
  try {
    for (const pref of ['no-preference','reduce']) await suite(browser,pref)
    console.log('PASS motion, keyboard, navigation race, responsive drawer and overflow')
  } finally { await browser.close() }
}
main().catch(e => {console.error(e); process.exitCode=1})
