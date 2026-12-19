const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm')
const src=require('node:fs').readFileSync(require('node:path').join(__dirname,'../app/src/main/assets/cloud.js'),'utf8')
function page(mobile=false,host='cg.163.com'){
  const events=[]
  const video={tagName:'VIDEO',readyState:4,videoWidth:1920,videoHeight:1080,
    getBoundingClientRect(){return {width:1280,height:800,left:0,top:0}},
    dispatchEvent(e){events.push(e)}}
  class Event{constructor(type,data){this.type=type;Object.assign(this,data)}}
  const window={location:{hostname:host,protocol:'https:'},document:{querySelectorAll:()=>[video]},navigator:{userAgent:mobile?'Android Mobile':'Windows NT'},
    innerWidth:1280,innerHeight:800,MouseEvent:Event,KeyboardEvent:Event}
  window.window=window
  vm.runInNewContext(src,window)
  return {api:window.nahida,events,video,window}
}
test('letterbox scaling, key release and click coordinates',()=>{
  const {api,events}=page()
  assert.deepEqual([...api.viewport()],[0,.05,1,.9])
  assert.ok(api.send('down','w'))
  assert.ok(api.send('down','mouse',.25,.5))
  api.stop()
  assert.equal(events[0].code,'KeyW')
  assert.equal(events[2].clientX,320)
  assert.equal(events[2].clientY,400)
  assert.deepEqual(events.map(e=>e.type),['keydown','mousemove','mousedown','keyup','mousemove','mouseup'])
})
test('mobile sends no desktop input',()=>{
  const {api,events}=page(true,'ys.mihoyo.com')
  assert.equal(api.send('down','w'),false);assert.equal(events.length,0)
})
test('paused video, background and other domains cannot start automation',()=>{
  const {api,video,window}=page()
  video.paused=true;assert.equal(api.viewport(),null);assert.equal(api.send('down','w'),false)
  video.paused=false;window.document.hidden=true;assert.equal(api.viewport(),null)
  assert.equal(page(false,'login.example.com').api.viewport(),null)
})
test('official uses the BetterGI adapter',()=>{
  const {api,window}=page(false,'ys.mihoyo.com'),keys=[]
  window.__ysInputInject={keyDown:k=>keys.push(k),keyUp:k=>keys.push(k)}
  api.send('down','1');api.stop()
  assert.deepEqual(keys,['Digit1','Digit1'])
})

test('non-fullscreen player with page zoom maps both capture and clicks',()=>{
  const {api,video,window,events}=page()
  window.visualViewport={offsetLeft:60,offsetTop:30,width:960,height:900}
  video.getBoundingClientRect=()=>({left:140,top:240,width:480,height:270})
  assert.deepEqual([...api.viewport()],[80/960,210/900,.5,.3])
  assert.ok(api.send('down','mouse',.25,.5))
  assert.equal(events[0].clientX,260)
  assert.equal(events[0].clientY,375)
  video.getBoundingClientRect=()=>({left:140,top:1440,width:480,height:270})
  assert.equal(api.viewport(),null)
})
test('prefer a live stream over decorative players',()=>{
  const {api,video,window}=page()
  window.document.querySelectorAll=()=>[video,{...video,srcObject:{},getBoundingClientRect:()=>({width:640,height:360,left:80,top:40})}]
  assert.deepEqual([...api.viewport()],[.0625,.05,.5,.45])
})
