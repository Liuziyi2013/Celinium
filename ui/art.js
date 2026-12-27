'use strict';
// Vector artwork for the offline edition. Every label is live ChordWeave text.
const Art = (() => {
  function svg(box, content, cls = '', fit = 'xMidYMid meet') {
    return `<svg class="${cls}" aria-hidden="true" viewBox="0 0 ${box}" preserveAspectRatio="${fit}" xmlns="http://www.w3.org/2000/svg">${content}</svg>`;
  }
  const disc = (x,y,r,fill) => `<circle cx="${x}" cy="${y}" r="${r}" fill="${fill}"/>`;
  const rect = (x,y,w,h,r,fill) => `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="${fill}"/>`;
  const label = (x,y,size,str,fill,w=600,align='middle') => `<text x="${x}" y="${y}" fill="${fill}" font-size="${size}" font-weight="${w}" text-anchor="${align}">${str}</text>`;
  const line = (d,stroke,width=3) => `<path d="${d}" fill="none" stroke="${stroke}" stroke-width="${width}" stroke-linecap="round" stroke-linejoin="round"/>`;
  const path = (d,fill) => `<path d="${d}" fill="${fill}"/>`;
  const repeat = (n,fn) => Array.from({length:n},(_,i)=>fn(i)).join('');
  const rotate = (deg,x,y,content) => `<g transform="rotate(${deg} ${x} ${y})">${content}</g>`;
  function flower(x,y,r,n,fill,depth=.12) {
    const angle = Math.PI / n;
    const point = (i,k) => (x+Math.cos(i*angle)*r*k).toFixed(2)+' '+(y+Math.sin(i*angle)*r*k).toFixed(2);
    const valley = 1-depth, peak = 2-valley*Math.cos(angle);
    return path('M'+point(0,valley)+repeat(n,i=>'Q'+point(2*i+1,peak)+' '+point(2*i+2,valley))+'Z',fill);
  }
  function spark(x,y,r,fill) {
    return `<g transform="translate(${x} ${y}) scale(${r/20})">${path('M0-20Q2-2 20 0Q2 2 0 20Q-2 2-20 0Q-2-2 0-20',fill)}</g>`;
  }
  const wave = (x,y,w,h,n,color,weight) => line('M'+x+' '+y+repeat(n*2,i=>'q'+w/4+' '+(i%2?h:-h)+' '+w/2+' 0'),color,weight);
  const mark = (x,y,r,c) => line(`M${x-r*.48} ${y}l${r*.33} ${r*.34} ${r*.66} -${r*.7}`,c,r*.16);
  const purple='#6442d6', ink='#211743', lime='#e9ff87', violet='#c8b6ff';

  // Miniature subject covers form a moving, edge-to-edge filmstrip in the masthead.
  function covers() {
    const geometry = rect(0,0,240,362,0,'#5651ed') +
      label(19,30,13,'01   /   数学','#fff',550,'start') + spark(213,26,12,lime) +
      flower(120,145,104,12,'url(#sunset)',.08) +
      rotate(-12,120,145,
        path('M57 94V191H184Z', '#fff8da') + path('M57 94L184 191H132Z','#fff0b2')+
        line('M57 94V191H184ZM57 175H73V191',ink,3.6)+
        label(46,148,19,'a',ink) + label(119,211,19,'b',ink) + label(134,139,20,'c',ink)) +
      label(120,283,32,'a² + b² = c²',lime,640) +
      rect(18,310,143,34,18,lime) + label(90,332,16,'勾股定理',ink) +
      disc(183,327,17,'#cac1ff') + mark(183,327,15,ink) + disc(221,327,17,'#cac1ff') + spark(221,327,11,ink);
    const orbit = rect(0,0,240,333,0,'#111039') +
      label(120,47,26,'万有引力','#e4ddff',520) +
      repeat(22,i=>disc((i*61+45)%217+9,65+(i*47)%196,i%2?1.1:1.6,'#9686d8')) +
      spark(184,83,13,'#c2bcff') + spark(40,218,8,'#f5a8cf') +
      rotate(-26,120,169,
        disc(120,169,73,'url(#planet)') +
        line('M47 153C-6 154-22 185 120 185S245 154 193 153','#fff7c4',5) +
        line('M47 148C-13 148-32 191 120 191S255 148 193 148','#fff7c4',1.2) +
        disc(213,181,9,lime)) +
      label(120,291,25,'F = Gm₁m₂ / r²','#eee4ff') + wave(76,312,18,5,5,'#a199ff',2);
    const timer = rect(0,0,240,315,0,'#221b31') +
      label(21,33,14,'专注计时','#ffdbfe',580,'start') +
      flower(120,143,95,14,'#cab6ff',.065) + disc(120,143,75,'#372165') +
      line('M120 68a75 75 0 1 1-69 46','#ffbbdd',9) + disc(51,114,6,'#fff1b8') +
      label(120,156,40,'25:00','#f4eaff',610) + rect(18,254,146,42,21,'#ceb9ff')+
      wave(45,275,18,7,5,'#34255a',3)+disc(200,275,21,'#ffbfeb')+path('M194 265v20l16-10Z',ink);
    const english = rect(0,0,240,346,0,'#f4c7ee') +
      label(20,32,13,'02   /   英语',ink,570,'start')+spark(212,29,12,ink)+
      rect(18,54,204,198,22,'#ffedcb') +
      rotate(16,123,150,flower(119,149,90,7,'#ff8c59',.2)) +
      label(117,180,88,'Aa','#402161',720)+spark(192,209,16,ink)+
      label(22,289,24,'remember',ink,680,'start') + label(22,318,15,'记住，想起',ink,450,'start') +
      disc(200,302,21,'#391b63')+line('M189 303h3m4-6v10m4-16v22m4-16v10m4-6h3','#f6dcff',2.5);
    const landscape = rect(0,0,240,354,0,'#d5edff') +
      rect(12,12,216,235,26,'url(#sky)') + disc(149,95,43,'#fff99c') +
      path('M12 169 68 98Q85 74 105 104L170 184L228 127V220Q228 247 202 247H38Q12 247 12 220Z','#596fee')+
      path('M12 202Q62 145 116 167T228 160V220Q228 247 202 247H38Q12 247 12 220Z','#c3e966')+
      path('M12 183Q43 162 109 203T228 191V220Q228 247 202 247H38Q12 247 12 220Z','#0e604c')+
      path('M12 219Q70 205 112 231L160 247H38Q12 247 12 219','#433abb') +
      spark(43,62,14,'white') + label(19,287,24,'等高线',ink,620,'start') + label(19,319,14,'地理   /   地形图',ink,520,'start') +
      flower(199,299,28,9,'#4843ba')+rotate(32,199,299,path('M199 281L206 299H192Z','#fff')+path('M199 317L206 299H192Z',lime));
    const waves = rect(0,0,240,326,0,'#092e43') +
      label(120,42,16,'三角函数','#e7fcff') +
      rect(16,63,208,178,24,'#052033')+
      repeat(7,i=>line('M'+(36+i*28)+' 79v145','#1b4056',1)) +
      repeat(5,i=>line('M26 '+(96+i*28)+'h188','#1b4056',1)) +
      line('M26 152h188M120 76v151','#51899b',1.6)+
      line('M27 152C74 360 166 -56 213 152','#76e8c8',5)+
      disc(120,152,7,'#ffdf89') + label(120,290,30,'y = sin x','#a7ffe8',550);
    const chart = rect(0,0,240,289,0,'#f6f0ff') +
      label(20,35,14,'本周进度',ink,580,'start') + label(20,91,48,'86%',ink,660,'start')+
      flower(188,66,30,10,'#d3b8ff') + mark(188,66,25,ink) +
      repeat(7,i=>rect(19+i*29,115,24,111,12,'#e1d9fe')+rect(19+i*29,226-[50,87,39,70,106,71,62][i],24,[50,87,39,70,106,71,62][i],12,i===4?'#f281aa':'#7160e4')+label(31+i*29,255,12,'一二三四五六日'[i],ink));
    const chemistry = rect(0,0,240,350,0,'#ffdbec') +
      rect(18,18,204,201,22,'#fa97ba') +
      repeat(3,i=>rotate(60*i,120,119,'<ellipse cx="120" cy="119" rx="85" ry="34" fill="none" stroke="#50275e" stroke-width="3"/>'))+
      disc(120,119,23,'#fff68d')+disc(66,93,8,ink)+disc(180,179,8,ink)+disc(138,46,8,ink)+
      label(22,265,27,'原子结构',ink,600,'start')+label(22,294,14,'化学   /   微观世界',ink,480,'start')+
      rect(22,316,196,9,4.5,'#f3b6ce')+rect(22,316,114,9,4.5,ink);
    return {geometry:[362,geometry],orbit:[333,orbit],timer:[315,timer],english:[346,english],
      landscape:[354,landscape],waves:[326,waves],chart:[289,chart],chemistry:[350,chemistry]};
  }

  function film() {
    const art = covers();
    const defs = `<svg class="art-defs" aria-hidden="true" width="0" height="0"><defs>
      <linearGradient id="planet" x1="10%" y1="0" x2="92%" y2="87%">
        <stop stop-color="#edff88"/><stop offset=".34" stop-color="#fc9cce"/><stop offset=".68" stop-color="#865bf6"/><stop offset="1" stop-color="#362581"/>
      </linearGradient>
      <linearGradient id="sunset" x1="5%" y1="35%" x2="90%" y2="82%">
        <stop stop-color="#ffadcf"/><stop offset=".5" stop-color="#ff9176"/><stop offset="1" stop-color="#ffcd5a"/>
      </linearGradient>
      <linearGradient id="sky" x1="0" y1="0" x2="10%" y2="100%">
        <stop stop-color="#72a3fe"/><stop offset=".55" stop-color="#ffa1b2"/><stop offset="1" stop-color="#ffe17e"/>
      </linearGradient>
      ${Object.entries(art).map(([name,[height,body]])=>`<symbol id="cover-${name}" viewBox="0 0 240 ${height}">${body}</symbol>`).join('')}
    </defs></svg>`;
    const rolls = [
      ['waves','chemistry','landscape','timer'], ['english','orbit','chart','waves'],
      ['timer','geometry','english','landscape'], ['landscape','waves','chemistry','geometry'],
      ['orbit','chart','timer','english']
    ];
    const strips = rolls.map(items => {
      const covers = items.map(name => svg('240 '+art[name][0],`<use href="#cover-${name}"/>`)).join('');
      return `<div class="film-roll"><div class="roll-track">${covers}${covers}</div></div>`;
    }).join('');
    return `<div class="film" aria-hidden="true">${defs}<div class="film-grid">${strips}</div></div>`;
  }

  function cover(kind) {
    const files = rect(0,0,400,200,0,'#b7e5ff') +
      rotate(-13,190,120,rect(92,38,192,151,22,'#153d8d')) +
      rotate(8,210,106,rect(116,31,192,151,22,'#effaff') + rect(128,43,168,127,14,'#84b2ff')+
        disc(173,83,22,'#fffe88')+path('M128 133L187 93L214 119L253 76L296 127V156Q296 170 282 170H142Q128 170 128 156Z','#3331a1')+
        path('M128 144Q168 110 223 140T296 135V156Q296 170 282 170H142Q128 170 128 156Z','#927ffe')) +
      spark(76,37,19,'#3651bd') + spark(331,145,31,'#2845c5');
    const paste = rect(0,0,400,200,0,'#f8c2ea') + flower(85,154,57,11,'#f791cb') + flower(311,48,50,11,'#ffe068')+
      rotate(-8,200,118,rect(122,28,156,198,23,'#6e2d86')+rect(135,41,130,177,13,'#fff4fd')+
        repeat(3,i=>rect(151,91+i*19,90-i*10,7,4,'#cb96ed'))+
        rect(159,20,82,36,12,'#381a5d')+disc(200,26,16,'#381a5d')+disc(200,26,6,'#f8c2ea'))+
      rotate(9,263,136,rect(190,102,148,72,20,'#382172')+label(264,147,26,'Ctrl + V','white',600));
    const inbox = rect(0,0,400,200,0,'#d1c2ff') +
      path('M91 80Q91 65 106 65H162L181 82H299Q314 82 314 97V160Q314 178 296 178H109Q91 178 91 160Z','#322170')+
      rotate(7,216,97,rect(144,27,144,125,17,'#fff3db')+wave(163,57,20,8,5,'#ff967e',5)+rect(163,74,88,6,3,'#f7b29d'))+
      path('M90 179L74 106Q72 94 85 94H309Q324 94 320 107L307 164Q303 179 288 179Z','#6950e8')+
      disc(204,134,27,lime)+line('M204 118v30m-12-12 12 12 12-12',ink,5)+spark(102,42,16,purple)+spark(321,53,25,purple);
    return svg('400 200',{files,paste,inbox}[kind],'cover-art','xMidYMid slice');
  }

  function banner(kind) {
    const visuals = {
      library:rect(0,0,560,200,0,'#d5c4ff')+
        rotate(-17,189,115,rect(108,12,142,210,23,'#5840c4')+label(177,116,63,'Aa','#ffdaff',650))+
        rotate(6,281,104,rect(215,8,143,204,24,'#ffc1e5')+flower(286,90,53,9,'#922863')+spark(286,90,34,'#ffe7ae')+rect(233,163,104,8,4,'#922863'))+
        rotate(23,371,133,rect(322,32,135,200,24,'#e3fd88')+path('M345 60V141H433Z','#5440cd')+rect(345,157,90,7,4,ink))+
        spark(61,63,29,ink)+spark(485,135,32,purple)+spark(509,58,13,purple),
      stats:rect(0,0,560,200,0,'#badaff')+repeat(6,i=>rect(72+i*65,190-[72,110,80,161,119,90][i],55,200,28,['#6563ef','#233973','#6759d7','#4533bd','#6d66ee','#8b78ff'][i]))+
        line('M60 138Q172 40 234 90T352 69T486 44','#efff92',8)+disc(390,50,13,'#efff92')+spark(469,123,29,ink),
      settings:rect(0,0,560,200,0,'#ffd1e7')+
        rotate(-10,278,90,
          rect(116,23,230,68,34,'#78345d')+disc(310,57,28,'#ffb3e0')+mark(310,57,22,'#78345d')+
          rect(153,111,270,68,34,'#f599cb')+disc(188,145,28,'#542144')+line('M179 136l18 18m-18 0 18-18','white',4))+
        flower(405,47,44,12,'#fdea8f') + spark(405,47,29,ink)+spark(101,150,25,'#78345d')
    };
    return svg('560 200',visuals[kind],'banner-art','xMidYMid slice');
  }
  function finish() {
    const confetti = repeat(30,i=> {
      const x=18+i*87%564, y=9+i*79%404;
      const color = [ink,'#5857e7','#fa81b4','#fff4ed',lime][i%5];
      return i%3===0 ? spark(x,y,8+i%18,color) : rotate(i*43,x,y,rect(x-4,y-12,9,23,i%2?2:5,color));
    });
    return svg('600 420',rect(0,0,600,420,0,'#c9b7ff')+confetti+
      rotate(-12,300,210,flower(300,210,178,12,'#4934b4',.09)+
      `<g class="finish-flower">${flower(300,210,164,12,lime,.1)}</g>`+
      disc(300,210,103,'#f7ffbe')+mark(300,210,113,'#4627ab'))+
      spark(136,127,34,'white')+spark(445,310,49,'#ff8aac')+spark(493,243,19,ink),'finish-art');
  }
  function badge(id) {
    const bg = {cards:flower(50,50,49,12,'currentColor',.075),clock:rotate(45,50,50,rect(10,10,80,80,23,'currentColor')),
      check:flower(50,50,50,6,'currentColor',.18),star:flower(50,50,50,10,'currentColor',.08)}[id];
    return `<span class="art-badge">${svg('100 100',bg)}${icon(id)}</span>`;
  }
  return {film, cover, banner, finish, badge};
})();
