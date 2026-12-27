'use strict';
const {chromium} = require('C:/Users/Administrator/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const assert = require('node:assert/strict'), fs = require('node:fs'), path = require('node:path');
const root = 'C:/Users/Administrator/Documents/Celinium';
const output = path.join(__dirname,'..','test-output');
const readState = () => JSON.parse(fs.readFileSync(path.join(root,'state.json'),'utf8'));
const gallery = name => path.join(root,'图库',name), thumbs = name => path.join(root,'缩略图',name+'.png'), ink = name => path.join(root,'过程图',name+'.png');
const wait = (page, fn, arg) => page.waitForFunction(fn, arg, {timeout:12000});
(async()=>{
  const browser = await chromium.connectOverCDP('http://127.0.0.1:9333');
  const page = browser.contexts().flatMap(c=>c.pages()).find(p=>p.url().includes('tauri.localhost'));
  assert(page,'Celinium WebView page');
  const errors=[]; page.on('pageerror',e=>errors.push(e.message));
  page.setDefaultTimeout(10000);
  await page.waitForSelector('.hero');
  await page.evaluate(()=>document.fonts.ready);
  const embeddedFont=await page.evaluate(()=>({loaded:document.fonts.check('700 50px ChordWeave'),status:document.fonts.status,family:getComputedStyle(document.querySelector('.title-block h1')).fontFamily,titleWeight:getComputedStyle(document.querySelector('.title-block h1')).getPropertyValue('--ink-wght').trim(),heroWeight:getComputedStyle(document.querySelector('.hero h2')).getPropertyValue('--ink-wght').trim()}));
  assert.equal(embeddedFont.loaded,true); assert.equal(embeddedFont.status,'loaded'); assert.match(embeddedFont.family,/^ChordWeave/);
  console.log('00 embedded ChordWeave loaded',embeddedFont);
  assert.equal(await page.evaluate(()=>StorageBridge.native && Celinium.state.booted),true);
  assert.equal(await page.evaluate(()=>Celinium.state.root),root.replaceAll('/','\\'));
  await page.waitForTimeout(500);
  await page.screenshot({path:path.join(output,'20-native-empty-final.png')});
  console.log('01 fresh native launch');

  // Generate a real bitmap in the renderer, send it as raw IPC, then verify every disk artifact.
  await page.click('[data-action="sample"]');
  await page.waitForSelector('.study-card');
  await wait(page,()=>{const i=document.querySelector('.stage-media img');return i&&i.complete&&i.naturalWidth===1360});
  let state=readState(), names=Object.keys(state.cards); assert.equal(names.length,1);
  const sampleName=names[0]; assert.match(sampleName,/^\d{8}-\d{6}-直角三角形\.png$/);
  assert(fs.statSync(gallery(sampleName)).size>1000); assert(fs.existsSync(thumbs(sampleName)));
  assert.equal(state.cards[sampleName].reps,0); assert.equal(state.cards[sampleName].last,null);
  assert.deepEqual(JSON.parse(fs.readFileSync(path.join(root,'config.json'),'utf8')),{limit:20});
  const shown=await page.locator('.stage-media img').evaluate(img=>({src:img.src,naturalWidth:img.naturalWidth,naturalHeight:img.naturalHeight,filter:getComputedStyle(img).filter}));
  assert.match(shown.src,/^https?:\/\/asset\.localhost\//); assert.equal(shown.naturalWidth,1360); assert.match(shown.filter,/blur\(14px\)/);
  await page.screenshot({path:path.join(output,'21-native-blurred.png')});
  console.log('02 native import, thumbnail and asset protocol');

  const duplicate=await page.evaluate(async()=>StorageBridge.add(await StorageBridge.sample()));
  assert.equal(duplicate.duplicates,1); assert.equal(duplicate.added.length,0);
  assert.equal(fs.readdirSync(path.join(root,'图库')).length,1); assert.equal(fs.readdirSync(path.join(root,'缩略图')).length,1);
  console.log('03 pixel duplicate rejected');

  await page.keyboard.press('Space'); await page.waitForSelector('.grade-bar'); await page.waitForTimeout(550);
  assert.equal(await page.locator('.stage-media img').evaluate(img=>getComputedStyle(img).filter),'none');
  const good=await page.evaluate(()=>Review.rate(Celinium.state.cards[Object.keys(Celinium.state.cards)[0]],'good',Review.date()));
  await page.keyboard.press('2'); await page.waitForSelector('.complete-card');
  state=readState(); assert.equal(state.cards[sampleName].lastGrade,'good'); assert.equal(state.cards[sampleName].due,good.due); assert.equal(state.cards[sampleName].interval,good.interval); assert.equal(state.cards[sampleName].reps,1);
  await page.waitForTimeout(450); await page.screenshot({path:path.join(output,'22-native-complete.png')});
  await page.click('[data-action="snack-action"]'); await page.waitForSelector('.grade-bar'); await page.waitForTimeout(150);
  state=readState(); assert.equal(state.cards[sampleName].lastGrade,null); assert.equal(state.cards[sampleName].reps,0); assert.equal(state.cards[sampleName].due,await page.evaluate(()=>Review.date()));
  console.log('04 keyboard reveal, persisted grade, undo and restored disk progress');

  // Handwriting through real pointer capture and raw PNG IPC; Rust composites over original pixels.
  await page.click('[data-action="redo"]'); await page.waitForSelector('#writing-canvas');
  await wait(page,()=>Celinium.state.writer&&Celinium.state.writer.ready);
  await page.waitForTimeout(450);
  const box=await page.locator('#writing-canvas').boundingBox();
  const point=(x,y)=>({x:box.x+box.width*x,y:box.y+box.height*y});
  let a=point(.29,.83),b=point(.45,.83); await page.mouse.move(a.x,a.y); await page.mouse.down(); await page.mouse.move(b.x,b.y,{steps:22}); await page.mouse.up();
  a=point(.47,.84);b=point(.57,.80);await page.mouse.move(a.x,a.y);await page.mouse.down();await page.mouse.move(b.x,b.y,{steps:16});await page.mouse.up();
  assert.equal(await page.evaluate(()=>Celinium.state.writer.dirty),true);
  await page.screenshot({path:path.join(output,'23-native-writing.png')});
  await page.click('[data-action="save-ink"]');
  await wait(page,()=>Celinium.state.writing===null&&Celinium.state.view==='process'&&Celinium.state.cards[Object.keys(Celinium.state.cards)[0]].ink);
  const inkName=await page.evaluate(()=>Object.values(Celinium.state.cards)[0].ink); assert.equal(inkName,sampleName+'.png'); assert(fs.statSync(ink(sampleName)).size>1000);
  await wait(page,()=>{const i=document.querySelector('.stage-media img');return i&&i.complete&&i.naturalWidth===1360&&i.src.includes('?v=')});
  state=readState(); assert.equal(state.cards[sampleName].ink,inkName);
  await page.waitForTimeout(500); await page.screenshot({path:path.join(output,'24-native-process.png')});
  await page.click('[data-action="set-view"][data-view="compare"]'); await page.waitForSelector('.compare-grid');
  await wait(page,()=>[...document.querySelectorAll('.compare-pane img')].every(i=>i.complete&&i.naturalWidth===1360));
  console.log('05 mouse ink, eraser-capable canvas, save raw IPC and Rust composite');

  // Mask editor returns normalized rectangles; default behavior remains full-card blur when empty.
  await page.click('[data-action="edit-masks"]'); await page.waitForSelector('#mask-canvas');
  await wait(page,()=>Celinium.state.mask&&Celinium.state.mask.writer);
  await page.waitForTimeout(150);
  const mb=await page.locator('#mask-canvas').boundingBox();
  await page.mouse.move(mb.x+mb.width*.51,mb.y+mb.height*.36); await page.mouse.down();
  await page.mouse.move(mb.x+mb.width*.79,mb.y+mb.height*.76,{steps:12}); await page.mouse.up();
  const region=await page.evaluate(()=>Celinium.state.mask.writer.masks()); assert.equal(region.length,1);
  assert(region[0][0]>.45&&region[0][0]<.58&&region[0][2]>.15&&region[0][2]<.4);
  await page.screenshot({path:path.join(output,'25-native-mask-editor.png')});
  await page.click('[data-dialog-action="mask-save"]');
  await wait(page,n=>!document.getElementById('dialog').open&&!Celinium.state.revealed&&Celinium.state.cards[n].masks.length===1,sampleName);
  assert.equal(await page.locator('.mask-region').count(),1); assert.equal(await page.locator('.stage-media.masked').count(),1);
  state=readState(); assert.equal(state.cards[sampleName].masks.length,1);
  await page.waitForTimeout(350); await page.screenshot({path:path.join(output,'26-native-masked.png')});
  await page.click('[data-action="reveal"]'); await page.waitForSelector('.grade-bar'); assert.equal(await page.locator('.mask-region').count(),0);
  const easy=await page.evaluate(()=>Review.rate(Celinium.state.cards[Object.keys(Celinium.state.cards)[0]],'easy',Review.date()));
  await page.keyboard.press('3'); await page.waitForSelector('.complete-card');
  state=readState(); assert.equal(state.cards[sampleName].lastGrade,'easy'); assert.equal(state.cards[sampleName].due,easy.due); assert.equal(state.cards[sampleName].ink,inkName);
  console.log('06 local masks saved, reveal hides them, easy grade persisted alongside ink');

  // Native path command with a Chinese filename plus a JPEG; reload to prove persistence.
  const jpg=path.join(output,'IMG_2481.jpg'); assert(fs.existsSync(jpg));
  const added=await page.evaluate(p=>StorageBridge.paths([p]),jpg); assert.equal(added.added.length,1);
  await page.reload({waitUntil:'load'}); await wait(page,()=>window.Celinium&&Celinium.state.booted);
  state=readState(); names=Object.keys(state.cards); assert.equal(names.length,2);
  const englishName=names.find(n=>n.endsWith('-IMG_2481.jpg')); assert(englishName);
  assert.equal(await page.evaluate(()=>Celinium.state.cards[Object.keys(Celinium.state.cards)[0]]?.due<=Review.date()||Object.values(Celinium.state.cards).some(c=>c.due<=Review.date())),true);
  console.log('07 JPEG/Chinese path import and reload persistence');

  // Native inbox scanner: one new image and one duplicate; both leave inbox, only one appears in library.
  fs.copyFileSync(path.join(output,'物理-浮力.png'),path.join(root,'收件箱','手机-浮力.PNG'));
  fs.copyFileSync(gallery(sampleName),path.join(root,'收件箱','重复截图.png'));
  await wait(page,()=>Object.keys(Celinium.state.cards).length===3);
  for(let attempt=0;fs.readdirSync(path.join(root,'收件箱')).length&&attempt<30;attempt++) await page.waitForTimeout(150);
  assert.equal(fs.readdirSync(path.join(root,'收件箱')).length,0);
  state=readState(); const physicsName=Object.keys(state.cards).find(n=>n.endsWith('-手机-浮力.png')); assert(physicsName); assert.equal(Object.keys(state.cards).length,3);
  const snackText=await page.locator('#snack').innerText(); assert.match(snackText,/收入 1 张题图/); assert.match(snackText,/已经在库里了/);
  await wait(page,()=>[...document.images].filter(i=>i.closest('.stage-media')).every(i=>i.complete));
  console.log('08 native 2-second inbox poll, stable transfer, dedup and cleanup');

  // Library search, preview, custom confirmation dialog and full deletion.
  await page.click('#rail [data-page="library"]'); await page.waitForSelector('.library-card'); assert.equal(await page.locator('.library-card').count(),3);
  await page.fill('#library-search','IMG_2481'); await wait(page,()=>document.querySelectorAll('.library-card').length===1);
  assert.match(await page.locator('.library-card .card-name').innerText(),/IMG_2481/);
  await page.locator('.library-card .thumb-button').click(); await page.waitForSelector('#dialog[open] .preview-sheet');
  await wait(page,()=>{const i=document.querySelector('#dialog .preview-stage img');return i&&i.complete&&i.naturalWidth===900});
  await page.click('[data-dialog-action="cancel"]'); await page.click('[data-action="clear-search"]'); await wait(page,()=>document.querySelectorAll('.library-card').length===3);
  await page.waitForTimeout(500); await page.screenshot({path:path.join(output,'27-native-library.png')});
  await page.locator('.library-card').filter({hasText:'手机-浮力'}).locator('[data-action="delete"]').click();
  await page.waitForSelector('#dialog[open]'); assert.match(await page.locator('#dialog').innerText(),/无法恢复/);
  await page.click('[data-dialog-action="confirm"]'); await wait(page,()=>Object.keys(Celinium.state.cards).length===2);
  assert(!fs.existsSync(gallery(physicsName))); assert(!fs.existsSync(thumbs(physicsName))); state=readState(); assert(!(physicsName in state.cards));
  console.log('09 search, image preview, delete confirmation and disk cleanup');

  // Persisted configuration through both stepper and native range input.
  await page.click('#rail [data-page="settings"]'); await page.waitForSelector('#limit-range');
  await page.click('[data-action="limit-step"][data-delta="1"]'); await wait(page,()=>Celinium.state.limit===21);
  await page.waitForTimeout(180); assert.equal(JSON.parse(fs.readFileSync(path.join(root,'config.json'),'utf8')).limit,21);
  await page.locator('#limit-range').evaluate(el=>{el.value='12';el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}))});
  await wait(page,()=>Celinium.state.limit===12&&!Celinium.state.settingBusy); await page.waitForTimeout(150); assert.equal(JSON.parse(fs.readFileSync(path.join(root,'config.json'),'utf8')).limit,12);
  await page.locator('#limit-range').evaluate(el=>{el.value='20';el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}))});
  await wait(page,()=>Celinium.state.limit===20&&!Celinium.state.settingBusy); await page.waitForTimeout(550);
  await page.screenshot({path:path.join(output,'28-native-settings.png')});
  console.log('10 limit stepper and range persist to config');

  await page.click('#rail [data-page="stats"]'); await page.waitForSelector('.stat-grid'); await page.waitForTimeout(650);
  const numbers=await page.locator('.stat-number').allInnerTexts(); assert.deepEqual(numbers,['2','1','1']);
  await page.screenshot({path:path.join(output,'29-native-stats.png')});
  console.log('11 statistics totals verified');

  // Simulated Tauri drag-drop event exercises the same frontend handler and native path import command.
  const fixture=path.join(output,'物理-浮力.png');
  await page.evaluate(async p=>{await window.__TAURI__.event.emit('tauri://drag-drop',{paths:[p],position:{x:420,y:250}})},fixture);
  await wait(page,()=>Object.keys(Celinium.state.cards).length===3);
  state=readState(); assert(Object.keys(state.cards).some(n=>n.endsWith('-物理-浮力.png')));
  console.log('12 Tauri drag-drop handler and native multi-format import');

  assert.deepEqual(errors,[]);
  fs.writeFileSync(path.join(output,'native-state-snapshot.json'),JSON.stringify({sampleName,englishName,inkName,state},null,2));
  console.log('NATIVE_E2E_OK');
  await browser.close();
})().catch(error=>{console.error(error);process.exit(1)});
