const {chromium}=require('C:/Users/Administrator/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const path=require('path'),{pathToFileURL}=require('url'),out=path.join(__dirname,'..','test-output');
(async()=>{
  const browser=await chromium.launch({executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true});
  const page=await browser.newPage({viewport:{width:1440,height:1000},deviceScaleFactor:1});
  const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.goto(pathToFileURL(path.join(__dirname,'..','ui','index.html')).href);
  await page.evaluate(()=>document.fonts.ready);
  console.log('font face',await page.evaluate(()=>({loaded:document.fonts.check('700 50px ChordWeave'),status:document.fonts.status,face:[...document.fonts].map(f=>[f.family,f.status,f.weight])})));
  const samples=[];
  for(let i=0;i<11;i++){
    samples.push(await page.evaluate(()=>{const h=document.querySelector('.title-block h1'),g=document.querySelector('.hero h2'),cs=getComputedStyle(h),cf=getComputedStyle(g);return {t:Math.round(performance.now()),title:cs.getPropertyValue('--ink-wght').trim(),hero:cf.getPropertyValue('--ink-wght').trim(),family:cs.fontFamily.split(',')[0],variation:cs.fontVariationSettings}}));
    await page.waitForTimeout(170);
  }
  console.log('ink timeline',samples);
  const distinct=new Set(samples.map(s=>s.title));if(distinct.size<3)throw Error('Title did not animate through distinct variable weights');
  const heroWeights=samples.map(s=>Number(s.hero));if(new Set(heroWeights).size<3)throw Error('Hero did not vary its live weight axis');
  await page.waitForTimeout(500);
  await page.screenshot({path:path.join(out,'30-font-hero.png')});
  await page.click('[data-action="sample"]');await page.waitForSelector('.study-card');await page.click('[data-action="reveal"]');await page.waitForSelector('.grade-bar');await page.waitForTimeout(1050);
  const grade=await page.locator('.grade-copy strong').evaluateAll(els=>els.map(e=>({text:e.textContent,weight:getComputedStyle(e).getPropertyValue('--ink-wght').trim(),variation:getComputedStyle(e).fontVariationSettings,family:getComputedStyle(e).fontFamily.split(',')[0]})));
  console.log('grade weights',grade);if(!grade.some(g=>Number(g.weight)>850)||!grade.some(g=>Number(g.weight)<600))throw Error('Grade axis does not express confidence');
  await page.hover('.grade-btn.easy');await page.waitForTimeout(600);
  const hovered=await page.locator('.grade-btn.easy .grade-copy strong').evaluate(e=>getComputedStyle(e).getPropertyValue('--ink-wght').trim());console.log('easy hover weight',hovered);if(Number(hovered)<880)throw Error('Hover did not animate variable weight');
  await page.screenshot({path:path.join(out,'31-font-grade.png')});
  await page.click('[data-grade="easy"]');await page.waitForSelector('.complete-card');await page.waitForTimeout(1250);
  const finish=await page.locator('.complete-copy h2').evaluate(e=>({weight:getComputedStyle(e).getPropertyValue('--ink-wght').trim(),variation:getComputedStyle(e).fontVariationSettings}));console.log('finish',finish);if(Number(finish.weight)<850)throw Error('Completion title is not heavy');
  await page.screenshot({path:path.join(out,'32-font-complete.png')});
  await page.click('[data-action="go"][data-page="stats"]');await page.waitForSelector('.stat-number');await page.waitForTimeout(550);
  const num=await page.locator('.stat-number').first().evaluate(e=>({weight:getComputedStyle(e).getPropertyValue('--ink-wght').trim(),variation:getComputedStyle(e).fontVariationSettings,family:getComputedStyle(e).fontFamily.split(',')[0]}));console.log('stat digits',num);if(Number(num.weight)<800)throw Error('Stat digits not animated');
  await page.screenshot({path:path.join(out,'33-font-stats.png')});
  const reduced=await browser.newPage({viewport:{width:1200,height:800},reducedMotion:'reduce'});await reduced.goto(pathToFileURL(path.join(__dirname,'..','ui','index.html')).href);await reduced.evaluate(()=>document.fonts.ready);
  const duration=await reduced.locator('.hero h2').evaluate(e=>getComputedStyle(e).animationDuration);console.log('reduced motion duration',duration);if(!(parseFloat(duration)<=.0001))throw Error('Reduced motion did not suppress variable animation');
  if(errors.length)throw Error(errors.join('\n'));
  console.log('FONT_ANIMATION_OK');await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
