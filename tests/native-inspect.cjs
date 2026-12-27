const {connectTestApp, output} = require('./native-context.cjs');
const path=require('node:path');
(async()=>{
  const {browser,page}=await connectTestApp();
  console.log('title',await page.title());
  console.log('app',await page.evaluate(()=>({tauri:!!window.__TAURI__,keys:Object.keys(window.__TAURI__||{}),state:window.Celinium&&Celinium.state,bridge:typeof StorageBridge!=='undefined'&&StorageBridge.native,html:document.querySelector('#page').textContent.slice(0,180)})));
  await page.screenshot({path:path.join(output,'20-native-empty.png')});
  await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
