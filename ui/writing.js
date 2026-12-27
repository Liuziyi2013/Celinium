'use strict';
// Coordinates are relative to the original image, independent of zoom and orientation.
function createWriter(canvas, card, masking, savedInk, report) {
  const ctx=canvas.getContext('2d'), history=[], baseMasks=structuredClone(card.masks);
  let pointer=null, live=null, mode='pen', base=null, held=false, cancelled=false;
  let finger=true, dirty=false, ready=!savedInk;
  const point=e=>{
    const rect=canvas.getBoundingClientRect(), clamp=n=>Math.max(0,Math.min(1,n));
    return [clamp((e.clientX-rect.left)/rect.width),clamp((e.clientY-rect.top)/rect.height),e.pointerType==='pen'?Math.max(.08,e.pressure):.5];
  };
  function bounds(a,b){return [Math.min(a[0],b[0]),Math.min(a[1],b[1]),Math.abs(a[0]-b[0]),Math.abs(a[1]-b[1])]}
  function line(stroke,a,b){
    const w=canvas.width,h=canvas.height;
    ctx.globalCompositeOperation=stroke.mode==='eraser'?'destination-out':'source-over';
    ctx.lineCap=ctx.lineJoin='round';ctx.strokeStyle='#d83736';
    ctx.lineWidth=stroke.width*w*(stroke.mode==='eraser'?1:.45+1.1*(b[2]+a[2])/2);
    ctx.beginPath();ctx.moveTo(w*a[0],h*a[1]);ctx.lineTo(w*b[0]+.01,h*b[1]);ctx.stroke();
    ctx.globalCompositeOperation='source-over';
  }
  function maskRect(r){
    const [x,y,w,h]=r, W=canvas.width,H=canvas.height;
    ctx.lineWidth=Math.max(2,W*.003);ctx.strokeStyle='#5030b6';ctx.fillStyle='#946df770';
    ctx.fillRect(x*W,y*H,w*W,h*H);ctx.strokeRect(x*W,y*H,w*W,h*H);
  }
  function masks(){let m=baseMasks.slice();for(const s of history){if(s.mode==='clear')m=[];else if(s.mode==='remove')m.splice(s.index,1);else m.push(s.rect)}return m}
  function draw(){
    const w=canvas.width,h=canvas.height;
    ctx.clearRect(0,0,w,h);
    if(masking){masks().forEach(maskRect);if(live)maskRect(live.rect);return}
    if(base)ctx.drawImage(base,0,0,w,h);
    for(const s of history){
      if(s.mode==='clear'){ctx.clearRect(0,0,w,h);continue}
      s.points.forEach((b,i)=>line(s,s.points[Math.max(0,i-1)],b));
    }
  }
  function undo(){if(!ready||pointer!==null)return;history.pop();dirty=!!history.length;draw()}
  function clear(){if(!ready||pointer!==null)return;history.push({mode:'clear'});dirty=true;draw()}
  function start(e){
    if(!ready||pointer!==null||e.button!==0&&e.button!==5||e.pointerType==='touch'&&!finger&&!masking)return;
    e.preventDefault();canvas.setPointerCapture(e.pointerId);pointer=e.pointerId;
    const p=point(e);
    if(masking)live={mode:'mask',start:p,rect:bounds(p,p)};
    else {
      const tool=e.button===5?'eraser':mode;
      live={mode:tool,width:(tool==='eraser'?30:3.4)/canvas.getBoundingClientRect().width,points:[p]};
      line(live,p,p);
    }
  }
  function move(e){
    if(pointer!==e.pointerId||!live)return;
    if(masking){live.rect=bounds(live.start,point(e));draw();return}
    const events=e.getCoalescedEvents?.();
    for(const current of events?.length?events:[e]){const p=point(current);line(live,live.points.at(-1),p);live.points.push(p)}
  }
  function finish(e){
    if(pointer!==e.pointerId||!live)return;
    if(e.type==='pointerup')move(e);
    if(masking){
      if(live.rect[2]>.004&&live.rect[3]>.004){if(masks().length<64)history.push(live);else report('最多遮挡 64 个区域')}
      else{
        const [x,y]=live.start;
        const index=masks().findLastIndex(([a,b,w,h])=>x>=a&&y>=b&&x<=a+w&&y<=b+h);
        if(index>=0)history.push({mode:'remove',index});
      }
    }else history.push(live);
    pointer=live=null;dirty=!!history.length;if(masking)draw();
  }
  const scale=Math.min(4096/Math.max(card.width,card.height),Math.max(1,canvas.getBoundingClientRect().width*devicePixelRatio/card.width));
  canvas.width=Math.max(1,Math.round(card.width*scale));canvas.height=Math.max(1,Math.round(card.height*scale));
  if(savedInk){
    const img=new Image();img.onload=()=>{if(!cancelled){base=img;ready=true;draw()}};
    img.onerror=()=>{if(!cancelled)report('旧笔迹无法读取，请退出并检查过程图文件')};img.src=savedInk;
  }
  canvas.onpointerdown=start;canvas.onpointermove=move;
  canvas.onpointerup=canvas.onlostpointercapture=canvas.onpointercancel=finish;
  draw();
  return {undo,clear,masks,get dirty(){return dirty||!!live},get ready(){return ready&&!live},
    tool(t){mode=t;canvas.style.cursor=t==='eraser'?'cell':'crosshair'},
    touch(value){finger=value},dispose(){cancelled=true;canvas.width=canvas.height=1},
    blob(){return new Promise(resolve=>canvas.toBlob(resolve,'image/png'))}};
}
