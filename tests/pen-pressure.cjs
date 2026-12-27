'use strict';
const {chromium}=require('C:/Users/Administrator/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const path=require('path'),{pathToFileURL}=require('url'),assert=require('node:assert/strict');
(async()=>{
  const browser=await chromium.launch({executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true});
  const page=await browser.newPage({viewport:{width:1440,height:1000}});
  await page.goto(pathToFileURL(path.join(__dirname,'..','ui','index.html')).href);
  await page.click('[data-action="sample"]');await page.waitForSelector('.study-card');await page.click('[data-action="redo"]');await page.waitForSelector('#writing-canvas');
  const widths=await page.evaluate(async()=>{
    await document.fonts.ready;
    const canvas=document.getElementById('writing-canvas');canvas.setPointerCapture=()=>{};canvas.releasePointerCapture=()=>{};
    const rect=canvas.getBoundingClientRect();
    const fire=(type,x,y,pressure)=>canvas.dispatchEvent(new PointerEvent(type,{bubbles:true,cancelable:true,pointerId:17,pointerType:'pen',button:type==='pointermove'?-1:0,buttons:type==='pointerup'?0:1,clientX:rect.left+x*rect.width,clientY:rect.top+y*rect.height,pressure}));
    const stroke=(y,pressure)=>{fire('pointerdown',.27,y,pressure);for(let i=1;i<=28;i++)fire('pointermove',.27+i/100,y+.001,pressure);fire('pointerup',.55,y+.001,pressure)};
    stroke(.755,.1);stroke(.825,1);stroke(.89,.5);
    const ctx=canvas.getContext('2d'),dpr=canvas.width/canvas.height,data=ctx.getImageData(0,0,canvas.width,canvas.height).data;
    const thickness=(y,pressure)=>{const x=Math.round(canvas.width*.4),center=Math.round(y*canvas.height),rows=[];for(let py=center-20;py<=center+20;py++){if(data[(py*canvas.width+x)*4+3]>80)rows.push(py)}return rows.length?Math.max(...rows)-Math.min(...rows)+1:0};
    return {pixels:[canvas.width,canvas.height],light:thickness(.755,.1),heavy:thickness(.825,1),fallback:thickness(.89,.5),dirty:Celinium.state.writer.dirty};
  });
  console.log('pen pressure strokes',widths);
  assert(widths.light>=1&&widths.heavy>widths.light*1.8);assert(widths.fallback>widths.light&&widths.fallback<widths.heavy);assert(widths.dirty);
  console.log('PEN_PRESSURE_OK');await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
