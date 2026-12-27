'use strict';
const {chromium}=require('C:/Users/Administrator/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
(async()=>{
  const browser=await chromium.connectOverCDP('http://127.0.0.1:9333');
  const page=browser.contexts().flatMap(c=>c.pages()).find(p=>p.url().includes('tauri.localhost'));
  const before=await page.evaluate(()=>Object.keys(Celinium.state.cards).length);
  console.log('focus before paste',await page.evaluate(()=>document.activeElement&&document.activeElement.outerHTML.slice(0,100)));
  await page.keyboard.press('Control+v');
  await page.waitForTimeout(1600);
  const now=await page.evaluate(()=>Object.keys(Celinium.state.cards).length);
  if(now===before){
    console.log('after key',await page.evaluate(()=>({snack:Celinium.state.snack,importing:Celinium.state.importing})));
    const direct=await page.evaluate(async()=>{try{return await StorageBridge.paste()}catch(e){return {error:String(e)}}});
    console.log('direct bridge',direct&&direct.error?direct.error:direct);
    await page.waitForTimeout(300);
    console.log('snack after direct',await page.evaluate(()=>Celinium.state.snack));
  }
  await page.waitForFunction(n=>Object.keys(Celinium.state.cards).length===n+1,before,{timeout:3000});
  const result=await page.evaluate(()=>Object.keys(Celinium.state.cards).map(name=>({name,card:Celinium.state.cards[name]})));
  const created=result.find(item=>item.name.endsWith('-截图.png'));assert(created,'clipboard screenshot stored as image');
  const root='C:/Users/Administrator/Documents/Celinium';
  assert(fs.statSync(path.join(root,'图库',created.name)).size>1000);
  assert(fs.statSync(path.join(root,'缩略图',created.name+'.png')).size>500);
  assert(fs.statSync(path.join(root,'图库',created.name)).isFile());
  assert.match(await page.locator('#snack').innerText(),/收入 1 张题图/);
  console.log('NATIVE_CTRL_V_OK',created.name,created.card.width+'x'+created.card.height);
  await browser.close();
})().catch(error=>{console.error(error);process.exit(1)});
