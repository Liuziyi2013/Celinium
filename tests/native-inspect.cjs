const {chromium} = require('C:/Users/Administrator/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const fs=require('fs'),path=require('path');
(async()=>{
  const browser=await chromium.connectOverCDP('http://127.0.0.1:9333');
  const contexts=browser.contexts(); console.log('contexts',contexts.length);
  const pages=contexts.flatMap(c=>c.pages()); console.log('pages',pages.map(p=>p.url()));
  const page=pages.find(p=>p.url().includes('tauri.localhost'))||pages[0];
  console.log('title',await page.title());
  console.log('app',await page.evaluate(()=>({tauri:!!window.__TAURI__,keys:Object.keys(window.__TAURI__||{}),state:window.Celinium&&Celinium.state,bridge:typeof StorageBridge!=='undefined'&&StorageBridge.native,html:document.querySelector('#page').textContent.slice(0,180)})));
  await page.screenshot({path:path.join(__dirname,'..','test-output','20-native-empty.png')});
  await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
