const {chromium} = require('C:/Users/Administrator/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const fs = require('fs'), path = require('path'), {pathToFileURL} = require('url');
(async()=>{
  fs.mkdirSync(path.join(__dirname,'..','test-output'),{recursive:true});
  const browser = await chromium.launch({executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true});
  const page = await browser.newPage({viewport:{width:1440,height:1000},deviceScaleFactor:1});
  const errors=[]; page.on('pageerror',e=>errors.push(e.message)); page.on('console',m=>{if(m.type()==='error')errors.push(m.text())});
  await page.goto(pathToFileURL(path.join(__dirname,'..','ui','index.html')).href);
  await page.waitForSelector('.hero');
  await page.screenshot({path:path.join(__dirname,'..','test-output','01-empty.png'),fullPage:true});
  console.log('empty',await page.locator('h1').innerText(),await page.locator('.hero').isVisible(),errors);
  await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
