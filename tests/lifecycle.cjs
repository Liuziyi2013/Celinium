'use strict';
// Exercise WebView2 lifecycle events in a browser with a private, in-memory Tauri stub.
const assert = require('node:assert/strict');
const {chromium, edge, url} = require('./browser.cjs');
async function setUpNative() {
  const image = document.createElement('canvas');
  image.width = 800; image.height = 480;
  const ctx = image.getContext('2d');
  ctx.fillStyle = '#fff';ctx.fillRect(0,0,800,480);
  ctx.fillStyle = '#000';ctx.fillRect(420,180,160,80);
  const src = image.toDataURL();
  const api = window.testWindow = {
    closed:0, loads:0, failInk:false, failMasks:false,
    async destroy(){this.closed++},
    async onCloseRequested(handler){this.closeRequest = handler},
    async onDragDropEvent(handler){this.onDrag = handler},
    async request(){
      let blocked = false;
      await this.closeRequest({preventDefault(){blocked = true}});
      if (!blocked) await this.destroy();
      return blocked;
    }
  };
  const card = {due:'2026-12-31',interval:0,ease:2.5,reps:0,lapses:0,last:null,lastGrade:null,
    width:800,height:480,hash:'1'.repeat(64),masks:[[.5,.3,.3,.3]],ink:null};
  window.__TAURI__ = {
    webviewWindow:{getCurrentWebviewWindow:()=>api},
    core:{
      convertFileSrc(){return src},
      async invoke(command,args){
        if (command==='load_library') {
          if (++api.loads === 1) throw Error('题库正在使用');
          return {cards:{'练习.png':structuredClone(card)},root:'test',limit:20,alerts:[]};
        }
        if (command==='sync_connection_load') return null;
        if (command==='scan_inbox') return {added:[],duplicates:0,errors:[]};
        if (command==='save_ink') {
          if (api.failInk) throw Error('测试写入失败');
          if (api.delayInk) await new Promise(resolve=>api.finishInk=resolve);
          return '练习.png.png';
        }
        if (command==='update_card') {
          const changes=args.changes;
          if (api.failMasks && changes.masks) throw Error('测试写入失败');
          Object.assign(card,structuredClone(changes.progress || changes));
          return;
        }
        throw Error('Unexpected command '+command);
      }
    }
  };
}
async function draw(page, selector){
  const {x,y,width:w,height:h} = await page.locator(selector).boundingBox();
  await page.mouse.move(x+w*.1,y+h*.1);
  await page.mouse.down();
  await page.mouse.move(x+w*.38,y+h*.39,{steps:6});
  await page.mouse.up();
}
(async()=>{
  const browser=await chromium.launch({executablePath:edge,headless:true});
  try {
    const page=await browser.newPage({reducedMotion:'reduce',viewport:{width:1180,height:800}});
    const errors=[];
    page.on('pageerror',e=>errors.push(e.message));
    page.setDefaultTimeout(5000);
    await page.clock.setFixedTime(new Date(2026,11,31,23,59));
    await page.addInitScript(setUpNative);
    const click=action=>page.click('[data-action="'+action+'"]');
    const dialog=action=>page.click('#dialog [data-dialog-action="'+action+'"]');
    const confirm=action=>page.click('#confirm-dialog [data-dialog-action="'+action+'"]');
    const close=()=>page.evaluate(()=>testWindow.request());
    await page.goto(url);
    await page.waitForSelector('.review-error');
    await page.click('#rail [data-page="home"]');
    await click('retry-load');
    await page.waitForSelector('.study-card');
    assert.equal(await page.evaluate(()=>testWindow.loads),2);
    await click('edit-masks');
    await page.waitForFunction(()=>Celinium.state.mask.writer);
    await draw(page,'#mask-canvas');
    assert(await close());
    assert.match(await page.innerText('#confirm-dialog'),/遮挡修改/);
    await confirm('cancel');
    await page.evaluate(()=>testWindow.failMasks=true);
    await dialog('mask-save');
    assert.match(await page.innerText('.mask-instructions'),/测试写入失败/);
    assert.equal(await page.evaluate(()=>Celinium.state.mask.writer.masks().length),2);
    await dialog('cancel');
    await confirm('confirm');
    assert.equal(await page.locator('.mask-region').count(),1);
    await click('redo');
    await draw(page,'#writing-canvas');
    assert(await close());
    assert(await close());
    assert.equal(await page.locator('dialog[open]').count(),1);
    await confirm('cancel');
    assert.equal(await page.evaluate(()=>testWindow.closed),0);
    await page.evaluate(()=>{window.writerBefore=Celinium.state.writer});
    await page.clock.setFixedTime(new Date(2027,0,1,0,1));
    await page.evaluate(()=>window.dispatchEvent(new Event('focus')));
    assert(await page.evaluate(()=>writerBefore===Celinium.state.writer && writerBefore.dirty));
    assert(await page.evaluate(()=>!document.body.dispatchEvent(new KeyboardEvent('keydown',{key:'F5',cancelable:true,bubbles:true}))));
    await page.evaluate(()=>testWindow.failInk=true);
    await click('save-ink');
    assert.match(await page.innerText('#snack'),/测试写入失败/);
    assert(await page.evaluate(()=>Celinium.state.writer.dirty && !document.querySelector('#page').inert));
    await page.evaluate(()=>{testWindow.failInk=false;testWindow.delayInk=true});
    await click('save-ink');
    await page.waitForFunction(()=>!!testWindow.finishInk);
    assert(await close());
    assert.equal(await page.locator('dialog[open]').count(),0);
    await page.evaluate(()=>testWindow.finishInk());
    await page.waitForSelector('.grade-bar');
    assert.equal(await page.evaluate(()=>testWindow.closed),0);
    assert.match(await page.innerText('.review-header'),/1月1日/);
    await page.click('[data-grade="good"]');
    await page.waitForSelector('.complete-card');
    assert.equal(await page.evaluate(()=>Celinium.state.cards['练习.png'].due),'2027-01-02');
    await page.clock.setFixedTime(new Date(2027,0,2,9));
    await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')));
    await page.waitForSelector('.study-card:not(.revealed)');
    assert.equal(await page.evaluate(()=>Celinium.state.round.day),'2027-01-02');
    assert.equal(await page.locator('.nav-badge').innerText(),'1');
    assert.equal(await close(),false);
    await click('redo');
    await draw(page,'#writing-canvas');
    assert(await close());
    await confirm('confirm');
    assert.equal(await page.evaluate(()=>testWindow.closed),2);
    assert.deepEqual(errors,[]);
    console.log('LIFECYCLE_OK retry, masks, close, failed save, drawing, midnight, wake, clean exit');
  } finally {await browser.close()}
})().catch(error=>{console.error(error);process.exitCode=1});
