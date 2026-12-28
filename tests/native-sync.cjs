'use strict';
// Requires a build made with: cargo tauri build --features native-test-profile
// or python .tools/build.py build --release --offline --locked --features native-test-profile
const {connectTestApp, root, output} = require('./native-context.cjs');
const assert = require('node:assert/strict'), fs = require('node:fs'), path = require('node:path');
const wait = (page, fn, arg, timeout=20000) => page.waitForFunction(fn, arg, {timeout});
const {execFileSync} = require('node:child_process');
const fixtures = {
  webdav: ['dav','http://127.0.0.1:18080/dav'],
  smb: ['smb','smb://127.0.0.1:14450/CeliniumQA'],
};
const protocol=process.env.CELINIUM_PROTOCOL||'webdav';
const [folder,endpoint]=fixtures[protocol];
const fixture=process.env.CELINIUM_SYNC_FIXTURE;
assert.match(fixture || '',/^[a-z0-9-]{1,64}$/);
assert(process.env.CELINIUM_SYNC_TEST_ROOT,'Set CELINIUM_SYNC_TEST_ROOT to the local test server root');
const server=path.join(process.env.CELINIUM_SYNC_TEST_ROOT,folder,fixture);
const address=endpoint+'/'+fixture;
const interop=process.env.CELINIUM_INTEROP==='1';
const android = flavor => {
  const serial = flavor==='wear'?process.env.CELINIUM_WEAR_SERIAL:process.env.CELINIUM_PHONE_SERIAL;
  assert.match(serial||'',/^emulator-\d+$/);
  const id='com.celinium.app'+(flavor==='phone'?'':'.'+flavor)+'.debug.test';
  const log=execFileSync('adb',['-s',serial,'shell','am','instrument','-w','-e','interop',fixture,'-e','protocol',protocol,
    '-e','class','com.celinium.app.SyncCoreTest#interoperateWithDesktop',id+'/androidx.test.runner.AndroidJUnitRunner'],{encoding:'utf8',timeout:120000});
  assert.match(log,/OK \(1 test\)/);
  assert.doesNotMatch(log,/AssumptionViolated|skipped|ignored/i);
  console.log(protocol,flavor,'interoperability OK');
};
(async()=>{
  const {browser,page}=await connectTestApp();
  const errors=[]; page.on('pageerror',e=>errors.push(e.message)); page.setDefaultTimeout(12000);
  assert.equal(fs.existsSync(path.join(server,'Celinium')),false,'Use a fresh fixture');
  assert.equal(await page.evaluate(()=>Object.keys(Celinium.state.cards).length),0,'Use a fresh QA library');
  await page.waitForSelector('[data-action="sample"]');
  assert.equal(await page.evaluate(()=>StorageBridge.native && Celinium.state.booted),true);
  if(!await page.locator('.study-card').count()) await page.click('[data-action="sample"]');
  await wait(page,()=>Object.keys(Celinium.state.cards).length>=1);
  const localName=await page.evaluate(()=>Object.keys(Celinium.state.cards)[0]);
  if(await page.locator('[data-action="menu"]').isVisible()) await page.click('[data-action="menu"]');
  await page.click('#rail [data-page="settings"]'); await page.waitForSelector('.sync-card');
  assert.equal(await page.locator('.sync-card').getByText('未连接',{exact:true}).count(),1);
  // A cleartext opt-in only applies to HTTP. Other schemes must not save credentials.
  await page.fill('#sync-address','obsolete://nas/folder');
  await page.fill('#sync-username','celinium'); await page.fill('#sync-password','test-password');
  await page.check('#sync-allow-plain');
  await page.click('[data-action="sync-connect"]');
  await wait(page,()=>!Celinium.state.sync.busy && !!Celinium.state.sync.error);
  assert.match(await page.locator('.sync-error').innerText(),/仅支持 WebDAV.*SMB/);
  assert.equal(await page.evaluate(()=>Celinium.state.sync.connection),null);
  assert.equal(fs.existsSync(path.join(root,'.sync-connection.dpapi')),false);
  assert.equal(fs.existsSync(path.join(root,'sync.json')),false);
  await page.fill('#sync-address',address);
  if(protocol==='smb') await page.uncheck('#sync-allow-plain');
  assert.equal(await page.evaluate(()=>Celinium.state.sync.draft.password),'test-password');
  await page.click('[data-action="sync-connect"]');
  await wait(page,()=>{const s=Celinium.state.sync;return !s.busy && (s.error||s.pending||s.lastAt>0)});
  assert.equal(await page.evaluate(()=>Celinium.state.sync.error),null);
  const connected=await page.evaluate(()=>({sync:Celinium.state.sync, root:Celinium.state.root, cards:Object.keys(Celinium.state.cards).length}));
  assert.equal(connected.sync.connection.password,undefined);assert.equal(connected.sync.connection.hasPassword,true);
  assert.equal(connected.sync.error,null);assert.equal(connected.sync.connection.address,address);assert.equal(connected.sync.connection.library.length,32);assert.equal(connected.cards,1);
  await page.waitForSelector('.sync-connected');
  assert.match(await page.locator('.sync-connected').innerText(),/已连接/);
  const credential=fs.readFileSync(path.join(root,'.sync-connection.dpapi'));
  for(const secret of ['test-password','celinium',address]) assert.equal(credential.includes(Buffer.from(secret)),false);
  const config=fs.readFileSync(path.join(server,'Celinium','config.json'),'utf8');
  assert.equal(config.includes('test-password'),false);assert.equal(config.includes('username'),false);assert(config.includes(connected.sync.connection.library));
  const savedState=JSON.parse(fs.readFileSync(path.join(root,'state.json'),'utf8'));assert(savedState.cards[localName]);
  assert(fs.existsSync(path.join(server,'Celinium','rev-000000000001','index.json')));
  assert(JSON.parse(fs.readFileSync(path.join(root,'sync.json'),'utf8')).version===1);
  await page.screenshot({path:path.join(output,'40-native-sync-connected.png')});
  console.log('01 native Windows connection, DPAPI and shared config verified');

  const first=connected.sync.lastAt;await page.waitForTimeout(10);
  await page.click('[data-action="sync-now"]');
  await wait(page,prev=>{const s=Celinium.state.sync;return !s.busy&&s.lastAt>prev},first);
  assert.equal(await page.evaluate(()=>Celinium.state.sync.error),null);
  assert((await page.evaluate(()=>Celinium.state.sync.lastAt))>first);
  console.log('02 manual sync completed without changes');

  // Automatic mode: commit a local grade directly to storage, then let the app's timer pick it up.
  await page.click('[data-action="sync-auto"]');await wait(page,()=>Celinium.state.sync.auto===true);
  assert.equal(await page.evaluate(()=>localStorage.getItem('celinium.sync.auto')),'1');
  const beforeAuto=await page.evaluate(()=>Celinium.state.sync.lastAt);
  await page.evaluate(async()=>{const k=Object.keys(Celinium.state.cards)[0];const p=Celinium.state.cards[k];await StorageBridge.update(k,{progress:Review.rate(p,'good',Review.date()),subject:'几何'})});
  await page.evaluate(()=>{Celinium.state.sync.nextAt=Date.now()-1;});
  await wait(page,prev=>{const s=Celinium.state.sync;return !s.busy&&s.lastAt>prev},beforeAuto,15000);
  assert.equal(await page.evaluate(()=>Celinium.state.sync.error),null);
  assert(fs.existsSync(path.join(server,'Celinium','rev-000000000002','index.json')));
  console.log('03 automatic sync uploaded the offline grade');

  // A reload must recover the encrypted connection and allow manual sync without re-entering it.
  await page.reload();await wait(page,()=>Celinium.state.booted&&Celinium.state.sync.connection!==null);
  const restored=await page.evaluate(()=>({address:Celinium.state.sync.connection.address,auto:Celinium.state.sync.auto,password:Celinium.state.sync.connection.password,library:Celinium.state.sync.connection.library}));
  assert.equal(restored.address,address);assert.equal(restored.auto,true);assert.equal(restored.password,undefined);assert.equal(restored.library,connected.sync.connection.library);
  if(await page.locator('[data-action="menu"]').isVisible()) await page.click('[data-action="menu"]');
  await page.click('#rail [data-page="settings"]');await page.waitForSelector('.sync-connected');
  await page.screenshot({path:path.join(output,'41-native-sync-restored.png')});
  console.log('04 DPAPI connection restored after WebView reload');

  if(interop) {
    // Disable polling so each writer can observe the immediately preceding version.
    await page.click('[data-action="sync-auto"]');await wait(page,()=>Celinium.state.sync.auto===false);
    for(const flavor of ['phone','watch','wear']) android(flavor);
    const beforePull=await page.evaluate(()=>Celinium.state.sync.lastAt);
    await page.click('[data-action="sync-now"]');
    await wait(page,prev=>{const s=Celinium.state.sync;return !s.busy&&(s.error||s.pending||s.lastAt>prev)},beforePull,30000);
    assert.equal(await page.evaluate(()=>Celinium.state.sync.error),null);
    const card=await page.evaluate(k=>Celinium.state.cards[k],localName);
    assert.equal(card.lastGrade,'easy');assert.equal(card.reps,2);
    assert.equal(await page.evaluate(k=>Celinium.state.round?.queue.includes(k) ?? false,localName),false);
    assert.equal(card.subject,'几何');assert.deepEqual(card.masks,[[.125,.25,.25,.25],[.5,.5,.25,.25]]);
    const final=JSON.parse(fs.readFileSync(path.join(server,'Celinium','rev-000000000005','index.json'),'utf8'));
    const record=Object.values(final.cards)[0];
    assert.equal(record.photo.version,1);assert.equal(record.ink.version,3);
    const ink=fs.readFileSync(path.join(root,'过程图',card.ink));
    assert(ink.equals(fs.readFileSync(path.join(server,'Celinium','rev-000000000003',record.ink.id))));
    assert.equal(require('node:crypto').createHash('sha256').update(ink).digest('hex'),record.ink.id);
    assert.equal(JSON.parse(fs.readFileSync(path.join(root,'sync.json'),'utf8')).version,5);
    assert.equal(fs.existsSync(path.join(server,'Celinium','rev-000000000006')),false);
    console.log('05 all four clients converged on the same five revisions');
  }
  await page.click('[data-action="sync-disconnect"]');await page.waitForSelector('.confirm-sheet');
  await page.click('.confirm-sheet [data-dialog-action="confirm"]');await wait(page,()=>Celinium.state.sync.connection===null);
  assert.equal(fs.existsSync(path.join(root,'.sync-connection.dpapi')),false);assert.equal(await page.evaluate(()=>Celinium.state.sync.auto),false);
  assert.equal(await page.evaluate(()=>Object.keys(Celinium.state.cards).length),1);assert(fs.existsSync(path.join(root,'图库',localName)));
  assert.deepEqual(errors,[]);
  console.log('NATIVE_SYNC_OK',protocol,fixture);
  await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
