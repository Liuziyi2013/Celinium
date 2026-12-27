'use strict';
// Only attach to a separately built native test app with an isolated profile.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const {chromium} = require('./browser.cjs');
const output = path.resolve(__dirname,'../test-output');
const root = path.join(output,'native-profile');
function ensureTestRoot() {
  assert.equal(fs.realpathSync(output),path.join(fs.realpathSync(path.join(__dirname,'..')),'test-output'));
  for (const dir of [root,...['图库','缩略图','过程图','收件箱'].map(name=>path.join(root,name))]) {
    assert.equal(fs.realpathSync(dir),dir,'Refusing redirected test directory');
  }
}
async function connectTestApp() {
  ensureTestRoot();
  const port = Number(process.env.CELINIUM_TEST_PORT || 9333);
  assert(Number.isInteger(port) && port > 1023 && port <= 65535);
  const browser = await chromium.connectOverCDP('http://127.0.0.1:'+port);
  try {
    const pages = browser.contexts().flatMap(c=>c.pages()).filter(p=>/^https?:\/\/tauri\.localhost\//.test(p.url()));
    for (const page of pages) {
      const matches = await page.evaluate(dir => window.Celinium?.state?.booted && Celinium.state.root === dir && StorageBridge.native,root);
      if (matches) return {browser,page,root,output};
    }
    throw Error('No Celinium test window is using '+root+'. Production profiles cannot run this test.');
  } catch(error) { await browser.close(); throw error; }
}
module.exports = {connectTestApp,root,output};
if (require.main === module) connectTestApp().then(({browser})=>browser.close()).catch(e=>{console.error(e.message);process.exitCode=1;});
