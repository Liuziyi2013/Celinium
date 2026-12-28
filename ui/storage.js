'use strict';
const StorageBridge = (()=>{
  const tauri=window.__TAURI__, native=!!tauri;
  const call=tauri?.core.invoke;
  const hex=bytes=>Array.from(bytes,b=>b.toString(16).padStart(2,'0')).join('');
  const files=new Map(),inks=new Map();
  const preview={cards:{},root:'临时预览',limit:20,alerts:[]};
  let root='', revision=0;
  const clone=obj=>structuredClone(obj);
  async function load(){
    const data=native?await call('load_library'):clone(preview);
    root=data.root;
    return data;
  }
  function url(name,type='image'){
    if(!native)return (type==='ink'?inks:files).get(name);
    const folder={image:'图库',thumb:'缩略图',ink:'过程图'}[type];
    const file=root+'\\'+folder+'\\'+name+(type==='image'?'':'.png');
    return tauri.core.convertFileSrc(file)+(type==='ink'?'?v='+revision:'');
  }
  async function update(name,changes){
    if(native)return call('update_card',{name,changes});
    const card=preview.cards[name];
    Object.assign(card,clone(changes.progress||changes));
  }
  async function add(file){
    if(file.size>64*1024**2)throw Error('单张图片不能超过 64 MB');
    const bytes=await file.arrayBuffer();
    const stem=(file.name||'截图').replace(/\.[^.]+$/,'');
    if(native)return call('import_image',bytes,{headers:{'x-stem':hex(new TextEncoder().encode(stem))}});
    const bitmap=await createImageBitmap(file).catch(()=>{throw Error('无法读取这张图片')});
    const {width,height}=bitmap;bitmap.close();
    const hash=hex(new Uint8Array(await crypto.subtle.digest('SHA-256',bytes)));
    if(Object.values(preview.cards).some(c=>c.hash===hash))return {duplicates:1,errors:[],added:[]};
    const now=new Date(), pad=n=>String(n).padStart(2,'0');
    const stamp=now.getFullYear()+pad(now.getMonth()+1)+pad(now.getDate())+'-'+pad(now.getHours())+pad(now.getMinutes())+pad(now.getSeconds());
    const key=stamp+'-'+stem+'.png';
    let unique=key, index=1; while(preview.cards[unique]){index++;unique=stamp+'-'+stem+'-'+index+'.png'}
    files.set(unique,URL.createObjectURL(file));
    preview.cards[unique]={due:Review.date(),interval:0,ease:2.5,reps:0,lapses:0,last:null,lastGrade:null,ink:null,masks:[],hash,width,height,subject:''};
    return {duplicates:0,errors:[],added:[unique]};
  }
  async function remove(name){
    if(native)return call('delete_card',{name});
    for(const map of [files,inks]){if(map.has(name))URL.revokeObjectURL(map.get(name));map.delete(name)}
    delete preview.cards[name];
  }
  function imageReady(src){
    return new Promise((resolve,reject)=>{const image=new Image();image.onload=()=>resolve(image);image.onerror=()=>reject(Error('无法读取过程图'));image.src=src});
  }
  async function saveInk(name,card,blob){
    if(!blob)throw Error('画布导出失败');
    if(native){
      const filename=await call('save_ink',await blob.arrayBuffer(),{headers:{'x-card':card.hash,'x-card-key':hex(new TextEncoder().encode(name))}});
      revision=Date.now();return filename;
    }
    // Preview bridge mirrors the Rust composition: save a complete process image over the original.
    const base=await imageReady(files.get(name)), ink=await imageReady(URL.createObjectURL(blob));
    const canvas=document.createElement('canvas');canvas.width=card.width;canvas.height=card.height;
    const ctx=canvas.getContext('2d');ctx.drawImage(base,0,0,canvas.width,canvas.height);ctx.drawImage(ink,0,0,canvas.width,canvas.height);
    URL.revokeObjectURL(ink.src);
    const composed=await new Promise(resolve=>canvas.toBlob(resolve,'image/png'));
    if(inks.has(name))URL.revokeObjectURL(inks.get(name));
    inks.set(name,URL.createObjectURL(composed));return preview.cards[name].ink=name+'.png';
  }
  async function limit(limit){if(native)await call('set_limit',{limit});else preview.limit=limit}
  async function paste(){
    if(native)return call('paste_image');
    const items=await navigator.clipboard.read();
    for(const item of items){const type=item.types.find(v=>v.startsWith('image/'));if(type)return add(await item.getType(type))}
    throw Error('剪贴板里没有图片');
  }
  async function sample(){
    await document.fonts.load('600 40px ChordWeave');
    const canvas=document.createElement('canvas');canvas.width=1360;canvas.height=800;
    const ctx=canvas.getContext('2d');
    ctx.fillStyle='#fff';ctx.fillRect(0,0,1360,800);
    ctx.lineWidth=2;ctx.strokeStyle='#eeebf5';
    for(let i=92;i<800;i+=68){ctx.beginPath();ctx.moveTo(70,i);ctx.lineTo(1290,i);ctx.stroke()}
    function label(s,x,y,size,color='#21182b'){
      ctx.fillStyle=color;ctx.font='600 '+size+'px ChordWeave';ctx.fillText(s,x,y);
    }
    label('几何练习     /     勾股定理',78,70,27,'#6442d6');
    label('在直角三角形 ABC 中，∠C = 90°，AC = 6，BC = 8。',78,152,40);
    label('求斜边 AB 的长度。',78,222,40);
    ctx.lineWidth=6;ctx.strokeStyle='#38297a';ctx.beginPath();ctx.moveTo(156,304);ctx.lineTo(156,592);ctx.lineTo(540,592);ctx.closePath();ctx.stroke();ctx.strokeRect(156,560,32,32);
    for(const [v,x,y] of [['A',116,292],['C',110,637],['B',550,620],['6',102,460],['8',335,645],['?',358,420]])label(v,x,y,40,'#38297a');
    label('解',700,360,38,'#bd4039');label('AB² = 6² + 8²',700,432,46,'#bd4039');label('= 36 + 64 = 100',790,500,46,'#bd4039');label('AB = 10',700,588,49,'#bd4039');
    ctx.strokeStyle='#bd4039';ctx.lineWidth=4;ctx.beginPath();ctx.moveTo(696,601);ctx.lineTo(912,595);ctx.stroke();
    return new Promise(resolve=>canvas.toBlob(b=>resolve(new File([b],'直角三角形.png',{type:'image/png'}))));
  }
  return {native,load,url,add,remove,saveInk,update,limit,paste,sample,
    bumpRevision:()=>{if(native)revision=Date.now();},
    syncLoad:()=>call('sync_connection_load'),syncFinish:(ticket,accept)=>call('sync_finish',{ticket,accept}),
    syncClear:()=>call('sync_connection_clear'),syncNow:(connection,options)=>call('sync_now',{connection,options}),
    scan:()=>call('scan_inbox'),folder:inbox=>call('open_folder',{inbox}),
    paths:paths=>call('import_files',{paths})};
})();
