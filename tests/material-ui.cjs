'use strict';
// Render against in-memory cards only. No student data, network, or installed app required.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const {chromium, edge, url} = require('./browser.cjs');
const out = path.join(__dirname,'..','test-output','m3');
const sizes = [[380,550],[390,844],[440,660],[550,600],[600,940],[699,700],[700,550],[768,1024],[850,600],[900,600],[1000,680],[1024,768],[1180,800],[1280,720],[1300,820],[1440,1000],[1680,1050],[1920,1080]];
const errors = [], issues = [];
let checks=0;
const file = name=>path.join(out,name+'.png');
const shots = process.env.CAPTURE_M3==='1';
const ready = async page => page.evaluate(async()=>{
  await document.fonts.ready;
  await new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve)));
});
async function audit(page, where, photo=false) {
  await ready(page);
  const result=await page.evaluate(()=>{
    const main=document.querySelector('#main');
    const root=document.querySelector('dialog[open]') || document.body;
    const bad=[];
    const tiny=[];
    const name=e=>e.id || e.className || e.dataset.action || e.tagName;
    const visible=e=>e.getBoundingClientRect().width>0 && getComputedStyle(e).visibility!=='hidden';
    const find=(q)=>[...root.querySelectorAll(q)].filter(visible);
    if (main.scrollWidth>main.clientWidth+1) bad.push(['main overflow',main.scrollWidth-main.clientWidth]);
    if (['study','writing'].includes(main.dataset.page) && main.scrollHeight>main.clientHeight+2) bad.push(['study scroll',main.scrollHeight-main.clientHeight]);
    if(document.body.scrollWidth>innerWidth) bad.push('document overflow');
    if (root.querySelector('path[d="undefined"]')) bad.push('missing icon');
    for (const track of find('.range-wrap')) {
      const left = getComputedStyle(track,'::before');
      const right = getComputedStyle(track,'::after');
      const thumb = track.querySelector('input');
      const gap = track.clientWidth - parseFloat(left.width) - parseFloat(right.width);
      if (thumb.valueAsNumber>1 && thumb.valueAsNumber<200 && Math.abs(gap-16)>1) bad.push(['slider gap',gap]);
      if (right.backgroundColor==='rgba(0, 0, 0, 0)' || right.backgroundImage==='none') bad.push('missing slider track or stop');
    }
    for(const e of find('button, input, [role="group"], dialog, .stat-card, .title-block, .study-top, .hero-copy, .bar-day, .hardest-item, .sheet, .chart-head, .rail-nav, .panel, .round-panel, .grade-btn, .sheet-actions')){
      const r=e.getBoundingClientRect();
      if(r.left<-.5 || r.right>innerWidth+.5) bad.push([name(e),'horizontal bounds',Math.round(r.x),Math.round(r.right)]);
      if(e.tagName!=='INPUT' && e.scrollWidth-e.clientWidth>2) bad.push([name(e),'content overflow',e.scrollWidth-e.clientWidth]);
      if(e.tagName==='BUTTON' && !e.disabled && (r.width<55.95||r.height<55.95)) tiny.push([name(e),r.width,r.height]);
    }
    for(const e of find('body, body *')) {
      if (!(e instanceof HTMLElement || e.tagName==='text')) continue;
      const s=getComputedStyle(e);
      if([...e.childNodes].some(n=>n.nodeType===3&&n.textContent.trim()) && !/^"?ChordWeave"?$/.test(s.fontFamily)) bad.push([name(e),'font',s.fontFamily]);
    }
    for(const f of find('.mask-frame,.writer-frame,.image-frame')){
      const r=f.getBoundingClientRect(),host=f.parentElement.getBoundingClientRect();
      if (r.width<1 || r.height<1 || r.left<host.left-1 || r.top<host.top-1 || r.right>host.right+1 || r.bottom>host.bottom+1) bad.push([name(f),'cropped',r.toJSON(),host.toJSON()]);
    }
    const note=document.getElementById('snack');
    if(root===document.body && !note.hidden) {
      const a=note.getBoundingClientRect();
      for(const el of find('.grade-btn,.reveal-btn,.writer-dock button,.study-tools button')) {
        const b=el.getBoundingClientRect();
        if (b.bottom>a.top && a.bottom>b.top && a.left<b.right && b.left<a.right) bad.push([name(el),'covered by snack']);
      }
    }
    return {bad,tiny};
  });
  if (result.bad.length || result.tiny.length) issues.push([where,result]);
  checks++;
  if(shots && photo) await page.screenshot({path:file(where)});
}
async function fixture(page){
  await page.evaluate(async()=>{
    const names=['函数与图像','英语阅读 ABC 0123','物理 · 电路','图形的旋转','实验记录','平面几何与空间想象'.repeat(12),'分式化简','相似三角形','密度与浮力'];
    const sample=await StorageBridge.sample();
    const original=await createImageBitmap(sample);
    for(const [i,name] of names.entries()) {
      const c=document.createElement('canvas');
      c.width=i===2?500:1360;
      c.height=i===2?1100:i===7?433:800;
      const ctx=c.getContext('2d');
      ctx.fillStyle=['#f8f5ff','#e6f2fc','#fff7e4','#faebf4'][i%4];ctx.fillRect(0,0,c.width,c.height);
      if(i===5) ctx.drawImage(original,0,0);
      else {
        ctx.font='600 40px ChordWeave';ctx.fillStyle='#2b2044';ctx.fillText(name,50,86);
        ctx.font='520 36px ChordWeave';ctx.fillText(['y = 2x + 1','She goes to school by bus.','U = IR','∠AOB = 90°','温度与沸点','a² + b² = c²','1 / (x + 3)','AB / CD = 2','F = ρgV'][i],50,164);
        ctx.strokeStyle='#7865c6';ctx.lineWidth=6;
        for(let j=0;j<5;j++) { ctx.beginPath();ctx.moveTo(50,240+j*76);ctx.lineTo(500+60*j,240+j*76);ctx.stroke(); }
        ctx.fillStyle='#a52953';ctx.font='600 46px ChordWeave';ctx.fillText('解  '+(i+1),760,240);
      }
      const png=await new Promise(resolve=>c.toBlob(resolve,'image/png'));
      const result=await StorageBridge.add(new File([png],name+'.png',{type:'image/png'}));
      const id=result.added[0];
      const changes = {lapses:[2,0,2,0,3,1,2,6,2][i],reps:i,interval:i+1, due:Review.add(Review.date(),[0,3,0,3,2,0,5,3,6][i]),last:i%2?Review.date():null};
      await StorageBridge.update(id,{progress:changes});
    }
    const data=await StorageBridge.load();
    Object.assign(Celinium.state,{cards:data.cards,root:'C:\\Users\\Test\\Documents\\Celinium',page:'review'});
    Celinium.startRound();
    const namesByID=Object.keys(data.cards);
    const chosen=namesByID.find(n=>n.includes('平面几何'));
    Celinium.state.round.index=Celinium.state.round.queue.indexOf(chosen);
    await Celinium.navigate('review');
  });
}
async function sweep(page,name,details=[]){
  for(const [width,height] of sizes){
    await page.setViewportSize({width,height});
    await audit(page,name+'-'+width,details.includes(width));
  }
  console.log(name,checks,'views audited,',issues.length,'with issues');
}
async function draw(page,selector,from,to){
  const r=await page.locator(selector).boundingBox();
  await page.mouse.move(r.x+r.width*from[0],r.y+r.height*from[1]);await page.mouse.down();
  await page.mouse.move(r.x+r.width*to[0],r.y+r.height*to[1],{steps:12});await page.mouse.up();
}

(async()=>{
  fs.mkdirSync(out,{recursive:true});
  const browser=await chromium.launch({executablePath:edge,headless:true});
  try {
    const page=await browser.newPage({viewport:{width:1180,height:800},colorScheme:'light',reducedMotion:'reduce'});
    page.setDefaultTimeout(5000);
    page.on('pageerror',err=>errors.push(String(err)));
    page.on('console',msg=>{if(msg.type()==='error')errors.push(msg.text())});
    page.on('request',req=>{if(/^https?:/i.test(req.url()))errors.push('Unexpected network request')});
    const click=sel=>page.locator(sel).first().click();
    const go=p=>page.evaluate(next=>Celinium.navigate(next),p);
    await page.goto(url);
    await page.waitForSelector('.hero');
    await page.mouse.move(0,0);
    await sweep(page,'home',[380,390,768,1180,1280,1440,1920]);
    assert.deepEqual(await page.evaluate(()=>Array.from(document.fonts,f=>[f.family,f.status])),[['ChordWeave','loaded']]);
    assert(await page.locator('.rail-switch[data-action="motion"]').isDisabled());
    await page.setViewportSize({width:1440,height:960});
    await click('.rail-switch[data-action="theme"]');
    await page.reload();await page.waitForSelector('.hero');
    assert.equal(await page.locator('html').getAttribute('data-theme'),'dark');
    await audit(page,'dark-home',true);
    await go('settings');
    await click('[data-theme-choice="system"]');
    assert.equal(await page.locator('html').getAttribute('data-theme'),'light');
    await page.emulateMedia({colorScheme:'dark'});
    await page.waitForSelector('html[data-theme="dark"]');
    await audit(page,'dark-settings',true);
    await page.emulateMedia({colorScheme:'light'});
    await page.waitForSelector('html[data-theme="light"]');
    await page.locator('#limit-range').press('ArrowRight');
    assert.equal(await page.locator('#limit-value').innerText(),'21');
    await page.locator('#limit-range').press('ArrowLeft');
    assert.equal(await page.locator('#limit-value').innerText(),'20');
    await go('library');
    await sweep(page,'empty-library',[380,1180]);
    await fixture(page);await page.waitForSelector('.study-card');
    assert.equal(await page.locator('[data-action="zoom"]').count(),0);
    await sweep(page,'review',[380,390,700,768,1180,1440]);
    await page.keyboard.press('Space');
    await page.waitForSelector('.grade-bar');
    await sweep(page,'grade',[380,390,768,1180,1440]);
    await click('[data-action="edit-masks"]');
    await page.waitForFunction(()=>Celinium.state.mask.writer!==null);
    await draw(page,'#mask-canvas',[.48,.37],[.92,.8]);
    await page.keyboard.press('Escape');
    await page.waitForSelector('#confirm-dialog[open]');
    assert(await page.locator('#dialog[open] #mask-canvas').isVisible());
    await page.keyboard.press('Escape');
    await page.waitForSelector('#confirm-dialog',{state:'hidden'});
    assert.equal(await page.evaluate(()=>Celinium.state.mask.writer.masks().length),1);
    await page.keyboard.press('Control+z');
    assert.equal(await page.evaluate(()=>Celinium.state.mask.writer.masks().length),0);
    await draw(page,'#mask-canvas',[.48,.37],[.92,.8]);
    await sweep(page,'mask-editor',[380,390,1180]);
    await click('[data-dialog-action="mask-save"]');
    await page.waitForSelector('.mask-region');
    await sweep(page,'masked',[380,1180]);
    await click('[data-action="redo"]');
    await page.waitForSelector('#writing-canvas');
    const coverage=await page.locator('.writer-frame .mask-region').evaluate(rect=>{
      const {x,y,width,height}=rect.getBoundingClientRect();
      return [document.elementFromPoint(x+width/2,y+height/2).id,getComputedStyle(rect).backdropFilter];
    });
    assert.deepEqual(coverage,['writing-canvas','blur(14px)']);
    await click('[data-action="exit-writing"]');
    assert(await page.locator('.stage-media.masked .mask-region').isVisible());
    await click('[data-action="redo"]');
    await draw(page,'#writing-canvas',[.19,.85],[.52,.86]);
    await click('.rail-switch[data-action="theme"]');
    assert(await page.evaluate(()=>Celinium.state.writer.dirty));
    await page.keyboard.press('Control+f');
    await page.waitForSelector('dialog[open] .confirm-sheet');
    await click('[data-dialog-action="cancel"]');
    assert(await page.evaluate(()=>Celinium.state.writer.dirty));
    await sweep(page,'writer-dark',[380,390,768,1180,1440]);
    await click('[data-action="save-ink"]');
    await page.waitForSelector('.study-card.revealed .view-row');
    await sweep(page,'process-dark',[380,1180]);
    await click('[data-view="compare"]');
    await click('[data-action="redo"]');
    assert.equal(await page.locator('.writer-frame .mask-region').count(),0);
    await click('[data-action="exit-writing"]');
    assert(await page.locator('.compare-grid').isVisible());
    await click('.rail-switch[data-action="theme"]');
    await sweep(page,'compare',[380,390,700,1180]);
    await click('.compare-pane [data-action="zoom"]');
    await page.waitForSelector('#viewer[open]');
    await click('[data-action="zoom-in"]');
    await page.keyboard.press('+');
    assert.equal(await page.locator('#viewer output').innerText(),'200%');
    await sweep(page,'zoom',[380,390,1180]);
    await click('[data-action="zoom-reset"]');
    assert.equal(await page.locator('#viewer output').innerText(),'100%');
    await page.keyboard.press('Escape');
    assert(await page.locator('.compare-grid').isVisible());
    await click('#rail [data-page="home"]');
    await click('[data-action="resume"]');
    await page.waitForSelector('.compare-mode');
    await page.keyboard.press('2');
    await page.waitForSelector('[data-action="snack-action"]');
    await audit(page,'undo-toast',true);
    await click('[data-action="snack-action"]');
    await page.waitForSelector('.grade-bar');
    await page.keyboard.press('Control+f');
    assert.equal(await page.evaluate(()=>document.activeElement.id),'library-search');
    await page.fill('#library-search','abc');
    assert.equal(await page.locator('.library-card').count(),1);
    await page.fill('#library-search','不存在的题');
    await page.waitForSelector('.library-empty');
    await click('.search-clear');
    assert.equal(await page.locator('.library-card').count(),9);
    await sweep(page,'library',[380,390,768,1180,1440]);
    await page.locator('.library-card').filter({hasText:'平面几何'}).locator('.thumb-button').click();
    await click('[data-dialog-action="preview-view"][data-view="process"]');
    await click('.preview-stage [data-action="zoom"]');
    await page.waitForSelector('#viewer[open]');
    await page.keyboard.press('Escape');
    assert(await page.locator('.preview-sheet').isVisible());
    await sweep(page,'preview',[380,390,1180]);
    await page.keyboard.press('Escape');
    await click('[data-action="delete"]');
    await sweep(page,'confirm',[380,1180]);
    await click('[data-dialog-action="cancel"]');
    await go('stats');await sweep(page,'stats',[380,390,700,768,1180,1440]);
    await click('.rail-switch[data-action="theme"]');
    await page.setViewportSize({width:1180,height:800});
    await audit(page,'dark-stats',true);
    await go('settings');
    await click('[data-theme-choice="light"]');
    await sweep(page,'settings',[380,390,700,768,1180,1440]);
    await go('review');
    for(let i=0;i<3;i++){
      await page.keyboard.press('Space');await page.waitForSelector('.grade-bar');
      await page.keyboard.press('3'); await page.waitForFunction(()=>!Celinium.state.busy);
    }
    await page.waitForSelector('.complete-card');
    await sweep(page,'complete',[380,390,768,1180,1440]);
    await page.setViewportSize({width:390,height:844});
    await click('[data-action="menu"]');
    await audit(page,'drawer',true);
    await page.keyboard.press('Escape');
    assert(await page.locator('#rail').evaluate(el=>el.inert));
    await click('[data-action="menu"]');
    await click('#rail [data-page="home"]');
    await page.waitForSelector('.hero');
    await click('#mobile-top [data-action="search"]');
    await page.waitForSelector('#library-search:focus');
    await page.setViewportSize({width:1180,height:800});
    await go('home');
    await page.emulateMedia({reducedMotion:'no-preference'});
    await page.waitForSelector('html[data-motion="on"]');
    await click('.art-switch');
    await page.waitForSelector('html[data-motion="off"]');
    assert.equal(await page.locator('.rail-switch[data-action="motion"]').getAttribute('aria-checked'),'false');
    await page.reload();await page.waitForSelector('.hero');
    assert.equal(await page.locator('html').getAttribute('data-motion'),'off');
    await click('.rail-switch[data-action="motion"]');
    await page.waitForSelector('html[data-motion="on"]');
  } finally {
    await browser.close();
    fs.writeFileSync(path.join(out,'report.json'),JSON.stringify({checks,issues,errors},null,2));
    console.log('Issues:',JSON.stringify(issues.slice(0,8)),'Errors:',errors);
  }
  assert.equal(errors.length+issues.length,0);
  console.log('MATERIAL_UI_OK',checks);
})().catch(e=>{console.error(e);process.exitCode=1});
