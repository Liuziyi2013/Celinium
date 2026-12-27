'use strict';
const {connectTestApp, root} = require('./native-context.cjs');
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
(async()=>{
  const {browser,page}=await connectTestApp();
  const before=await page.evaluate(()=>Object.keys(Celinium.state.cards).length);
  console.log('focus before paste',await page.evaluate(()=>document.activeElement&&document.activeElement.outerHTML.slice(0,100)));
  await page.keyboard.press('Control+v');
  await page.waitForFunction(n=>Object.keys(Celinium.state.cards).length===n+1,before,{timeout:8000});
  const result=await page.evaluate(()=>Object.keys(Celinium.state.cards).map(name=>({name,card:Celinium.state.cards[name]})));
  const created=result.find(item=>item.name.endsWith('-截图.png'));assert(created,'clipboard screenshot stored as image');

  assert(fs.statSync(path.join(root,'图库',created.name)).size>1000);
  assert(fs.statSync(path.join(root,'缩略图',created.name+'.png')).size>500);
  assert(fs.statSync(path.join(root,'图库',created.name)).isFile());
  assert.match(await page.locator('#snack').innerText(),/收入 1 张题图/);
  console.log('NATIVE_CTRL_V_OK',created.name,created.card.width+'x'+created.card.height);
  await browser.close();
})().catch(error=>{console.error(error);process.exit(1)});
