'use strict';
const Views = (() => {
  const esc = value => String(value ?? '').replace(/[&<>"']/g, ch => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[ch]));
  const labelOf = name => name.replace(/^\d{8}-\d{6}-/, '').replace(/\.(jpe?g|png|webp|gif|bmp)$/i, '');
  const formatDate = (day, options) => new Intl.DateTimeFormat('zh-CN', options).format(new Date(day + 'T12:00:00'));
  const longDate = day => formatDate(day, {month:'long',day:'numeric',weekday:'long'});
  const shortDate = day => formatDate(day, {weekday:'short'});
  const nextDue = cards => Object.values(cards).map(c=>c.due).filter(d=>d>Review.date()).sort()[0] || '';
  const navItems = [
    {page:'home',label:'首页',icon:'home'},
    {page:'review',label:'复习',icon:'book'},
    {page:'library',label:'题库',icon:'cards'},
    {page:'stats',label:'统计',icon:'stats'},
    {page:'settings',label:'设置',icon:'settings'}
  ];
  function motionControl(kind) {
    const text = Appearance.reduced ? '系统已开启减少动态效果' : Appearance.playing ? '暂停动效' : '开启动效';
    return `<button class="${kind}" data-action="motion" aria-label="${text}" title="${text}" role="switch" aria-checked="${Appearance.playing}" ${Appearance.reduced?'disabled':''}>
      ${icon(Appearance.playing?'pause':'play')}<span>${text}</span></button>`;
  }
  function themeControl() {
    const text = Appearance.isDark ? '切换到浅色模式' : '切换到深色模式';
    return `<button class="rail-switch" data-action="theme" role="switch" aria-checked="${Appearance.isDark}" aria-label="${text}" title="${text}">
      ${icon(Appearance.isDark?'sun':'moon')}<span>${text}</span></button>`;
  }
  function searchButton() {
    return `<button class="search-fab" data-action="search" aria-label="搜索题库" aria-keyshortcuts="Control+f" title="搜索题库 (Ctrl + F)">${icon('search')}<span>搜索题库</span></button>`;
  }
  function mobileHeader() {
    return `<button class="icon-btn" data-action="menu" aria-controls="rail" aria-expanded="false" aria-label="打开导航">${icon('menu')}</button>
      <button class="mobile-brand" data-action="go" data-page="home" aria-label="Celinium 首页">Celinium</button>
      <button class="icon-btn mobile-add" data-action="pick-files" aria-label="导入题图" hidden>${icon('plus')}</button>${searchButton()}`;
  }
  function rail(state) {
    const hasCards = Object.keys(state.cards).length>0;
    const current = state.page==='review' && !hasCards ? 'home' : state.page;
    const destinations = navItems.filter(item=>hasCards || item.page!=='review');
    const due = Review.due(state.cards).length;
    return `<div class="drawer-head">Celinium<button class="icon-btn" data-action="close-menu" aria-label="关闭导航">${icon('close')}</button></div>
      ${searchButton()}
      <nav class="rail-nav" aria-label="主导航">${destinations.map(item => {
        const selected = item.page === current;
        return `<button class="nav-item" data-action="go" data-page="${item.page}" ${selected?'aria-current="page"':''}>
          <span class="nav-glyph">${icon(item.icon, selected)}${item.page==='review' && due ? `<span class="nav-badge" aria-label="${due} 张待复习">${due>99?'99+':due}</span>`:''}</span>
          <span>${item.label}</span></button>`;
      }).join('')}</nav>
      <div class="rail-foot">${motionControl('rail-switch')}${themeControl()}</div>`;
  }
  function importButton(state, big = false) {
    return `<button class="btn btn-filled ${big?'btn-big':''}" data-action="pick-files" ${state.importing?'disabled':''}>${big?'':icon('plus')}<span>${state.importing?'导入中…':'导入题图'}</span></button>`;
  }
  function roundPanel(round) {
    const n=round.done.length, pct=round.total ? n/round.total*100 : 0;
    return `<div class="round-panel"><div class="round-progress">
      <div class="round-count"><span>本轮进度</span><strong>${n} <span>/ ${round.total}</span></strong></div>
      <div class="progress-track" role="progressbar" aria-label="本轮进度" aria-valuemin="0" aria-valuemax="${round.total}" aria-valuenow="${n}" style="--progress:${pct}%">
        <div class="progress-fill"></div></div></div>${Art.badge('star')}</div>`;
  }
  function header(state) {
    if (state.writing || state.page==='home') return '';
    if (state.page==='review') {
      if (!state.round || state.round.done.length>=state.round.total || !Object.keys(state.cards).length) return '';
      return `<div class="topbar review-header"><div class="title-block"><div><h1>今日复习</h1><p>${longDate(Review.date())}</p></div>
        <div class="top-actions"><button class="icon-btn" data-action="paste" title="粘贴截图 (Ctrl + V)" aria-label="粘贴截图" ${state.importing?'disabled':''}>${icon('paste')}</button>${importButton(state)}</div></div>
        ${roundPanel(state.round)}</div>`;
    }
    const [title, text] = {
      library:['我的题库', '按文件名查找原题和手写过程。'],
      stats:['学习统计', longDate(Review.date())],
      settings:['设置','调整每轮题量、外观和动效。']
    }[state.page];
    return `<div class="topbar"><div class="title-block"><div><h1>${title}</h1><p>${text}</p></div>${state.page==='library'?importButton(state):''}</div>
      <div class="banner-visual">${Art.banner(state.page)}</div></div>`;
  }
  function home(state) {
    const count=Object.keys(state.cards).length, due=Review.due(state.cards).length;
    const active=state.round && state.round.done.length<state.round.total;
    const next=nextDue(state.cards);
    const summary = active ? `本轮还有 ${state.round.queue.length} 张错题待复习。先自己解一遍，再揭晓答案。`
      : due ? `今天还有 ${due} 张题图到期。每轮最多复习 ${state.limit} 张。`
      : next ? `今天的复习已完成。下次复习在 ${longDate(next)}。`
      : '拍下错题，遮住答案，再独立做一遍。每次评分后，自动安排下次复习。';
    const actions = due || active ? `<button class="btn btn-filled btn-big" data-action="resume">${active && (state.round.done.length || state.revealed)?'继续复习':'开始复习'}</button>
      <button class="btn btn-text try-sample" data-action="pick-files">导入题图${icon('plus')}</button>`
      : importButton(state,true) + (count ? `<button class="btn btn-text try-sample" data-action="go" data-page="library">查看题库${icon('forward')}</button>`
      : `<button class="btn btn-text try-sample" data-action="sample" ${state.importing?'disabled':''}>试试示例${icon('forward')}</button>`);
    const intake = [
      ['pick-files','files','选择图片','从电脑多选图片，或直接拖进窗口。'],
      ['paste','paste','粘贴截图','按 Win + Shift + S 截图，再按 Ctrl + V 粘贴。'],
      ['open-inbox','inbox','打开收件箱','把手机照片传到这个文件夹，自动收进题库。']
    ];
    return `<div class="page-wrap hero">
      <section class="masthead" aria-labelledby="welcome-title">
        <div class="hero-copy title-block"><h1 id="welcome-title">Celinium</h1>
          <p>${summary}</p>
          <div class="hero-actions">${actions}</div>
        </div>
        <div class="hero-art">${Art.film()}${motionControl('art-switch')}</div>
      </section>
      <section class="intake"><h2>收录错题</h2>
        <div class="intake-grid">${intake.map(([action,kind,title,desc]) => `<button class="intake-card" data-action="${action}">
          ${Art.cover(kind)}<span class="intake-copy"><strong>${title}</strong><span>${desc}</span></span></button>`).join('')}
        </div>
        <div class="offline-note">${icon('lock')}资料默认保存在本机，可在设置中开启同步</div>
      </section>
    </div>`;
  }
  function maskLayer(masks) {
    return `<div class="mask-layer" aria-hidden="true">${masks.map(([x,y,w,h])=>`<div class="mask-region" style="left:${x*100}%;top:${y*100}%;width:${w*100}%;height:${h*100}%"></div>`).join('')}</div>`;
  }
  function frame(src, alt, zoom=true, extra='') {
    const control=zoom?`role="button" tabindex="0" data-action="zoom" aria-label="放大查看${esc(alt)}"`:'';
    return `<div class="image-frame" ${control}>${src?`<img src="${esc(src)}" alt="${esc(alt)}" draggable="false">`:''}${extra}</div>`;
  }
  function imageViewer(src,alt) {
    return `<div class="viewer-top"><h2 id="viewer-title">${esc(alt)}</h2>
        <div class="segmented" role="group" aria-label="图片缩放">
          <button data-action="zoom-out" aria-label="缩小" disabled>${icon('minus')}</button>
          <button data-action="zoom-reset" aria-label="适应窗口" title="适应窗口"><output aria-live="polite">100%</output></button>
          <button data-action="zoom-in" aria-label="放大">${icon('plus')}</button>
        </div>
        <button class="icon-btn" data-action="zoom-close" autofocus aria-label="关闭大图">${icon('close')}</button>
      </div><div class="viewer-pan" tabindex="0" aria-label="放大后拖动查看图片">
        <img src="${esc(src)}" alt="${esc(alt)}" draggable="false"></div>`;
  }
  function viewRow(view, preview=false) {
    const tabs = [['question','photo','题目'],['process','pen','我的过程']];
    if (!preview) tabs.push(['compare','compare','并排对比']);
    return `<div class="view-row"><div class="segmented view-tabs" role="group" aria-label="查看方式">
      ${tabs.map(([value,glyph,text])=>`<button aria-pressed="${value===view}" ${preview?'data-dialog-action="preview-view"':'data-action="set-view"'} data-view="${value}">${icon(glyph)}${text}</button>`).join('')}
    </div></div>`;
  }
  function stage(key,card,state) {
    const label=labelOf(key), ratio=card.width/card.height;
    const base=StorageBridge.url(key,'image'), ink=StorageBridge.url(key,'ink');
    if (state.view==='compare') {
      return `<div class="stage-media compare-mode" style="--ratio:${ratio}" aria-label="原题与我的过程并排对比"><div class="compare-grid">
        <figure class="compare-pane">${frame(base,label+'，原题')}<figcaption>原题</figcaption></figure>
        <figure class="compare-pane">${frame(ink,'我保存的手写过程')}<figcaption>我的过程</figcaption></figure>
      </div></div>`;
    }
    const process=state.view==='process', masked=!state.revealed && !process && card.masks.length>0;
    return `<div class="stage-media single ${masked?'masked':''}" style="--ratio:${ratio}" aria-label="${process?'我的过程':'题目'}，${state.revealed?'已揭晓':'已遮住答案'}">
      ${frame(process?ink:base,process?'我的手写过程':label+'，原题',state.revealed,masked?maskLayer(card.masks):'')}
    </div>`;
  }
  function gradeButton(grade, glyph, label, card, round) {
    const next=Review.rate(card,grade);
    const lastTry=(round.repeats[round.queue[round.index]] || 0)>=2;
    const hint=grade==='again' ? (lastTry?'下轮再练':'回队尾再练') : next.interval+' 天后';
    const key={again:'1',good:'2',easy:'3'}[grade];
    return `<button class="grade-btn ${grade}" data-action="grade" data-grade="${grade}" aria-label="${label}，${hint}" aria-keyshortcuts="${key}">
      ${icon(glyph,true)}<span class="grade-copy"><strong>${label}</strong><small>${hint}</small></span><kbd>${key}</kbd></button>`;
  }
  function studyCard(key,card,state) {
    const {round,revealed}=state, total=round.queue.length;
    const local=card.masks.length>0;
    const navigation=total>1 ? `<div class="round-nav" aria-label="切换题目">
      <button class="icon-btn" data-action="round-prev" aria-label="上一题" title="上一题（←）">${icon('left')}</button>
      <span>${round.index+1} / ${total}</span>
      <button class="icon-btn" data-action="round-next" aria-label="下一题" title="下一题（→）">${icon('right')}</button></div>` : '';
    const answer = revealed ? `<div class="grade-bar" role="group" aria-label="为这道题评分">
      ${gradeButton('again','refresh','忘了',card,round)}${gradeButton('good','check','还行',card,round)}${gradeButton('easy','star','熟了',card,round)}
      </div>` : `<div class="reveal-zone"><span class="reveal-hint">${icon(local?'mask':'hide')}${local?'已遮住 '+card.masks.length+' 处答案':'整张题图已模糊'}</span>
        <button class="btn btn-filled reveal-btn" data-action="reveal" aria-keyshortcuts="Space">${icon('eye')}看答案<kbd>空格</kbd></button></div>`;
    return `<div class="page-wrap study-page"><article class="study-card ${revealed?'revealed':''}" aria-label="当前题目">
      <div class="study-top"><div class="card-identity"><strong class="card-title" title="${esc(key)}">${esc(labelOf(key))}</strong>
        <span class="card-sub">到期 ${esc(card.due)} · 连续记住 ${card.reps} 次 · 忘过 ${card.lapses} 次</span></div>
        <div class="study-tools segmented"><button data-action="redo" aria-label="手写重做">${icon('pen')}<span>重做</span></button>
          <button data-action="edit-masks" aria-label="${local?'调整遮挡':'局部遮挡'}">${icon('mask')}<span>${local?'调整遮挡':'局部遮挡'}</span></button></div>${navigation}
      </div>
      ${revealed && card.ink?viewRow(state.view):''}${stage(key,card,state)}${answer}
    </article></div>`;
  }
  function metric(label, number, glyph, cls) {
    return `<article class="stat-card ${cls}"><div><span class="stat-label">${label}</span><div class="stat-number" style="--digits:${String(number).length}">${number}</div></div>${Art.badge(glyph)}</article>`;
  }
  function completion(state, completed) {
    const stats=Review.stats(state.cards), next=nextDue(state.cards);
    const title=completed?'这一轮，收工！':stats.studied?'今日已完成':'今天没有到期题';
    const text=stats.due ? `还有 ${stats.due} 张题图到期，可以再练一轮。` : next ? `下次复习在 ${longDate(next)}。` : '题库里的错题都已安排好复习时间。';
    return `<div class="page-wrap completion-page"><section class="complete-card">
      <div class="complete-copy title-block"><h1>今日复习</h1><h2>${title}</h2><p>${text}</p>
        <div class="complete-actions">${stats.due ? `<button class="btn btn-filled" data-action="start-round">${icon('refresh')}再练一轮</button>` : importButton(state)}
        <button class="btn btn-outline" data-action="go" data-page="library">查看题库${icon('forward')}</button></div></div>
      <div class="complete-art">${Art.finish()}</div></section>
      <div class="stat-grid">${completed?metric('本轮完成',state.round.done.length,'check','total'):metric('题库总数',stats.total,'cards','total')}
        ${metric('今日已复习',stats.studied,'star','done-now')}${metric('当前到期',stats.due,'clock','due-now')}</div></div>`;
  }
  function review(state) {
    if (!Object.keys(state.cards).length) return home(state);
    if (!state.round) return completion(state,false);
    if (state.round.done.length>=state.round.total) return completion(state,true);
    const key=state.round.queue[state.round.index];
    if (!key || !state.cards[key]) return `<div class="review-error">${Art.badge('cards')}<h2>找不到本题</h2><p>这道题可能已移出本轮队列。</p>
      <button class="btn btn-filled" data-action="reset-round">${icon('refresh')}重新安排本轮</button></div>`;
    return studyCard(key,state.cards[key],state);
  }
  function libraryResults(state) {
    const query=state.libraryQuery.trim().toLocaleLowerCase();
    const all=Object.entries(state.cards).sort((a,b)=>b[0].localeCompare(a[0]));
    const rows=all.filter(([name])=>name.toLocaleLowerCase().includes(query));
    const today=Review.date();
    if (!rows.length) {
      return `<div class="library-empty">${Art.badge('cards')}
        <h2>${query?'没有找到匹配的题图':'题库还是空的'}</h2>
        <p>${query?'换个文件名关键词试试。':'可以把图片拖进窗口，或按 Ctrl + V 粘贴截图。'}</p>
        <div class="empty-actions">${query?`<button class="btn btn-tonal" data-action="clear-search">清除搜索</button>`:
          `${importButton(state)}<button class="btn btn-outline" data-action="paste">${icon('paste')}粘贴截图</button>`}</div></div>`;
    }
    return `<div class="library-summary" role="status">${query?`共找到 ${rows.length} 张题图`:`全部题图 · ${all.length} 张`}</div>
      <div class="library-grid">${rows.map(([name,card],i)=>{
        const label=esc(labelOf(name)), key=esc(name), due=card.due<=today;
        return `<article class="library-card" style="--delay:${Math.min(i*35,245)}ms">
          <button class="thumb-button" data-action="preview" data-name="${key}" aria-label="查看 ${label}"><img src="${esc(StorageBridge.url(name,'thumb'))}" alt="${label}缩略图" loading="lazy" draggable="false"></button>
          <div class="card-body">
            <div class="thumb-badges">${due?'<span class="chip due">待复习</span>':''}${card.ink?`<span class="chip ink">${icon('pen')}有过程</span>`:''}${!due?`<span>${esc(card.due)} 到期</span>`:''}</div>
            <h3 class="card-name" title="${key}">${label}</h3>
            <p>${due?esc(card.due)+' 到期 · ':''}间隔 ${card.interval} 天 · 忘过 ${card.lapses} 次</p>
            <div class="card-actions"><button class="btn btn-text" data-action="preview" data-name="${key}">查看原题${icon('forward')}</button>
              <button class="icon-btn danger" data-action="delete" data-name="${key}" aria-label="删除 ${label}" title="删除题图">${icon('bin')}</button></div>
          </div></article>`;
      }).join('')}</div>`;
  }
  function library(state) {
    return `<div class="page-wrap library-page"><div class="library-tools"><div class="search-box" role="search">${icon('search')}
      <input id="library-search" type="search" autocomplete="off" spellcheck="false" placeholder="搜索题图文件名" aria-label="按文件名搜索题图" value="${esc(state.libraryQuery)}">
      <button class="icon-btn search-clear" data-action="clear-search" aria-label="清除搜索" ${state.libraryQuery?'':'hidden'}>${icon('close')}</button>
      </div></div><div id="library-grid-host">${libraryResults(state)}</div></div>`;
  }
  function stats(state) {
    const data=Review.stats(state.cards), max=Math.max(1,...data.upcoming.map(x=>x.count));
    const future=data.upcoming.reduce((a,b)=>a+b.count,0);
    const desc=data.upcoming.map(d=>d.day.slice(5)+' 到期 '+d.count+' 张').join('，');
    const bars=data.upcoming.map((item,i)=>{
      const pct=item.count?Math.max(4,item.count/max*100):0;
      return `<div class="bar-col ${item.count?'':'zero'}" style="--h:${pct}%;--delay:${i*45}ms" title="${item.day}，${item.count} 张">
        <div class="bar-area"><div class="bar-fill"><span class="bar-value">${item.count}</span></div></div>
        <span class="bar-day"><strong>${i===0?'明天':shortDate(item.day)}</strong>${item.day.slice(5).replace('-','/')}</span></div>`;
    }).join('');
    const hardest=data.hardest.length?`<div class="hardest-list">${data.hardest.map((name,i)=>
      `<button class="hardest-item" data-action="preview" data-name="${esc(name)}">
        <span class="hardest-rank">${i+1}</span><img class="hardest-thumb" src="${esc(StorageBridge.url(name,'thumb'))}" alt="" draggable="false">
        <span class="hardest-copy"><strong>${esc(labelOf(name))}</strong><small>到期 ${esc(state.cards[name].due)}</small></span>
        <span class="lapse-pill">${state.cards[name].lapses} 次</span></button>`).join('')}</div>`:
      `<div class="empty-mini">${Art.badge('star')}<strong>还没有遗忘记录</strong><p>评为「忘了」的题会出现在这里。</p></div>`;
    return `<div class="page-wrap stats-page"><div class="stat-grid">
      ${metric('题库总数',data.total,'cards','total')}${metric('今日到期',data.due,'clock','due-now')}${metric('今日已复习',data.studied,'check','done-now')}
      </div><div class="stats-columns"><section class="panel chart-panel">
        <div class="chart-head"><h2>未来 7 天</h2><span>共 ${future} 张到期</span></div>
        <div class="bars" role="img" aria-label="${desc}">${bars}</div>
      </section><section class="panel hardest-panel"><h2>常忘的题</h2><p>按「忘了」的累计次数排序，最多显示 5 张。</p>${hardest}</section></div></div>`;
  }
  function syncCard(state) {
    const s=state.sync||{}, c=s.connection, d=s.draft||{address:'',username:'',password:'',allowPlain:false};
    if(!StorageBridge.native) return `<section class="panel settings-card sync-card"><h2>多平台同步</h2><div class="sync-heading"><span class="sync-badge">Windows · Android</span></div>
      <p>安装桌面版后，可通过自己的 WebDAV 或 SMB 文件服务器，在电脑、安卓手机和手表之间同步原题、手写过程、遮挡区域和复习进度。</p>
      <p class="privacy-strip">${icon('lock')}当前是浏览器预览。同步默认关闭，连接后才会访问你填写的服务器。</p></section>`;
    const status=s.busy?'正在同步':s.pending?'等待选择':s.error?'需要检查':c?'已连接':'未连接';
    const tone=s.pending?'warn':s.error?'error':c?'ok':'';
    const formatTime=ts=>ts?new Date(ts).toLocaleString('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit'}):'尚未同步';
    const error=s.error?`<p class="sync-error" role="alert">${icon('info')}<span>${esc(s.error)}</span></p>`:'';
    let main='';
    if(s.pending){
      main=`<div class="sync-conflict" role="group" aria-label="同步冲突">
        <strong>两台设备改动了同一处，请选择保留哪份</strong>
        <p>本机题库暂时没有改动。选择后，另一份不会再出现在自动同步结果里。</p>
        <ul>${s.pending.messages.map(m=>`<li>${esc(m)}</li>`).join('')}</ul>
        <div class="sync-actions"><button class="btn btn-filled" data-action="sync-local" ${s.busy?'disabled':''}>${icon('check')}保留本机修改</button>
        <button class="btn btn-tonal" data-action="sync-remote" ${s.busy?'disabled':''}>${icon('refresh')}采用服务器修改</button>
        <button class="btn btn-text" data-action="sync-dismiss" ${s.busy?'disabled':''}>暂缓处理</button></div></div>`;
    } else if(c && !s.editing){
      main=`<div class="sync-connected"><div><span class="sync-label">已连接</span><code>${esc(c.address)}</code>${c.username?`<span class="sync-user">账号 ${esc(c.username)}</span>`:''}</div>
        <span class="sync-time">${s.busy?'正在与服务器核对题库…':'上次同步 · '+formatTime(s.lastAt)}</span></div>
        ${error}
        <div class="sync-actions">
          <button class="btn btn-filled" data-action="sync-now" ${s.busy?'disabled':''}>${icon('refresh')}${s.busy?'同步中…':'立即同步'}</button>
          <button class="sync-switch" data-action="sync-auto" role="switch" aria-checked="${!!s.auto}" ${s.busy?'disabled':''}><span>${icon('check')}</span>自动同步</button>
          <button class="btn btn-outline" data-action="sync-edit" ${s.busy?'disabled':''}>修改连接</button>
          <button class="btn btn-text danger" data-action="sync-disconnect" ${s.busy?'disabled':''}>断开</button>
        </div>
        <p class="sync-note">${icon('lock')}密码经 Windows 系统加密后仅保存在这台电脑。题库保存在服务器的 Celinium 资料夹内，其他设备连接同一位置即可使用。自动同步在应用打开时每 30 秒检查一次，断线后会自动重试。</p>`;
    } else {
      main=`<div class="sync-form" id="sync-form" role="group" aria-label="连接文件服务器">
        <div class="sync-fields">
          <label class="sync-field sync-wide"><span>服务器地址与目录</span><input id="sync-address" name="address" type="url" inputmode="url" spellcheck="false" placeholder="例如 https://nas.example.com/dav" value="${esc(d.address)}" ${s.busy?'disabled':''} required></label>
          <label class="sync-field"><span>用户名（可留空）</span><input id="sync-username" name="username" autocomplete="off" spellcheck="false" value="${esc(d.username)}" ${s.busy?'disabled':''}></label>
          <label class="sync-field"><span>密码或访问令牌</span><input id="sync-password" name="password" type="password" autocomplete="new-password" placeholder="${c?.hasPassword?'同一地址和账号可留空沿用':'密码或访问令牌'}" ${s.busy?'disabled':''}></label>
        </div>
        <p class="sync-protocols">WebDAV 支持 HTTPS。SMB 使用 smb://主机/共享名/目录。HTTP 会明文传输，请只在自己信任的局域网使用。</p>
        <label class="sync-plain"><input id="sync-allow-plain" type="checkbox" ${d.allowPlain?'checked':''} ${s.busy?'disabled':''}><span>我确认在此可信网络中使用未加密的 HTTP</span></label>
        ${error}
        <div class="sync-actions">
          <button class="btn btn-filled" data-action="sync-connect" ${s.busy?'disabled':''}>${icon('refresh')}${s.busy?'正在连接并核对题库…':'连接并同步'}</button>
          ${c?`<button class="btn btn-text" data-action="sync-cancel-edit" ${s.busy?'disabled':''}>取消</button>`:''}
        </div>
        <p class="sync-note">${icon('lock')}首次连接会在所选目录创建 Celinium/config.json。已有题库会先核对配置，再双向同步。损坏或不兼容的配置会保留原样。密码只保存在本机。</p>
      </div>`;
    }
    return `<section class="panel settings-card sync-card" aria-labelledby="sync-title">
      <div class="sync-heading"><div><h2 id="sync-title">多平台同步</h2><p>电脑、安卓手机和手表共用自己的文件服务器。</p></div><span class="sync-badge ${tone}" role="status">${status}</span></div>
      ${main}
    </section>`;
  }
  function settings(state) {
    const root=state.root||'文档\\Celinium';
    const active=state.round && state.round.done.length<state.round.total;
    return `<div class="page-wrap settings-page"><div class="settings-columns">
      <section class="panel settings-card limit-card">
        <h2>每轮题量</h2>
        <div class="limit-readout"><div class="limit-number"><output id="limit-value" for="limit-range">${state.limit}</output> 张</div>
          <div class="limit-stepper segmented"><button data-action="limit-step" data-delta="-1" aria-label="减少一张" ${state.limit<=1?'disabled':''}>${icon('minus')}</button>
          <button data-action="limit-step" data-delta="1" aria-label="增加一张" ${state.limit>=200?'disabled':''}>${icon('plus')}</button></div></div>
        <div class="range-wrap" style="--fraction:${(state.limit-1)/199}"><input id="limit-range" type="range" min="1" max="200" step="1" value="${state.limit}" aria-label="每轮复习张数">
        <div class="range-ends"><span>1 张</span><span>200 张</span></div></div>
        <p>${active?'本轮题量保持不变，新设置从下一轮生效。':'优先复习最早到期、忘过次数更多的题。'}</p>
      </section>
      <section class="panel settings-card appearance-card">
        <h2>外观与动效</h2><p>主题</p>
        <div class="segmented theme-picker" role="group" aria-label="主题">${[['system','auto','跟随系统'],['light','sun','浅色'],['dark','moon','深色']].map(([key,glyph,text])=>
          `<button data-action="set-theme" data-theme-choice="${key}" aria-pressed="${Appearance.theme===key}">${icon(glyph)}${text}</button>`).join('')}</div>
        <div class="motion-row"><div><strong>界面动效</strong><p class="motion-note">${motionDescription()}</p></div>
          <button class="motion-switch" data-action="motion" role="switch" aria-label="界面动效" aria-checked="${Appearance.playing}" ${Appearance.reduced?'disabled':''}><span>${icon('check')}</span></button>
        </div>
      </section>
      ${syncCard(state)}
      <section class="panel settings-card storage-card"><h2>本地存储</h2>
        <p>原题、过程图、缩略图和复习记录保存在这里。</p>
        <code class="storage-path">${esc(root)}</code>
        <div class="storage-actions"><button class="btn btn-tonal" data-action="open-folder" data-folder="root">${icon('folder')}打开资料夹</button>
        <button class="btn btn-outline" data-action="open-folder" data-folder="inbox">${icon('inbox')}打开收件箱</button></div>
        <p class="privacy-strip">${icon('lock')}未连接同步时，所有资料只保存在本机。</p>
      </section>
      <section class="panel settings-card tips-card"><h2>收录方式</h2>
        <ul class="tips-list"><li>${icon('photo')}<div><strong>导入或拖入图片</strong><p>支持 JPG、PNG、WebP、BMP 和 GIF。HEIC 请先转为 JPEG。</p></div></li>
        <li>${icon('paste')}<div><strong>粘贴截图</strong><p>按 Win + Shift + S 截图，回到应用按 Ctrl + V。</p></div></li>
        <li>${icon('inbox')}<div><strong>收件箱自动导入</strong><p>每 2 秒检查一次。保存原图和缩略图后，才移走收件箱内的文件。</p></div></li></ul>
      </section>
    </div></div>`;
  }
  function motionDescription() {
    return Appearance.reduced ? '系统已开启减少动态效果。' : '控制首页动画、字重变化和页面过渡。';
  }
  function sheetHead(title, subtitle, close='关闭') {
    return `<div class="sheet-head"><div><h2 id="dialogTitle">${esc(title)}</h2><p>${esc(subtitle)}</p></div>
      <button class="icon-btn" data-dialog-action="cancel" aria-label="${close}">${icon('close')}</button></div>`;
  }
  function maskDialog(key,card) {
    return `<div class="sheet mask-sheet">${sheetHead('局部遮挡','在原图上拖动，框选需要遮住的答案。')}
      <div class="mask-dialog-preview"><div class="mask-frame" style="--ratio:${card.width/card.height}">
        <img src="${esc(StorageBridge.url(key,'image'))}" alt="原题" draggable="false"><canvas id="mask-canvas" aria-label="拖动绘制遮挡区域，点按已有区域可移除"></canvas></div></div>
      <p class="mask-instructions" role="status">点选已有区域可移除。清空所有区域后保存，将恢复整图模糊。</p>
      <div class="sheet-actions"><button class="btn btn-text" data-dialog-action="mask-reset">${icon('refresh')}清空</button>
        <button class="btn btn-text" data-dialog-action="mask-undo">${icon('undo')}撤销</button>
        <button class="btn btn-outline" data-dialog-action="cancel">取消</button><button class="btn btn-filled" data-dialog-action="mask-save">保存遮挡</button></div>
    </div>`;
  }
  function previewDialog(key,card,view) {
    const label=labelOf(key), process=view==='process';
    return `<div class="sheet preview-sheet">${sheetHead(label,key,'关闭预览')}
      ${card.ink?viewRow(view,true):''}
      <div class="preview-stage" style="--ratio:${card.width/card.height}">${frame(StorageBridge.url(key,process?'ink':'image'),label+(process?'，我的过程':'，原题'))}</div>
      <div class="preview-meta"><span class="chip ${card.due<=Review.date()?'due':''}">${icon('clock')}到期 ${esc(card.due)}</span>
        <span class="chip">间隔 ${card.interval} 天</span><span class="chip">忘过 ${card.lapses} 次</span><span class="chip">连续记住 ${card.reps} 次</span>
        ${card.masks.length?`<span class="chip ink">${icon('mask')}${card.masks.length} 块遮挡</span>`:''}</div>
      <div class="sheet-actions"><button class="btn btn-tonal" data-dialog-action="cancel">关闭</button></div></div>`;
  }
  function confirmDialog(title, body, confirmLabel, danger) {
    return `<div class="sheet confirm-sheet"><div class="dialog-badge ${danger?'danger':''}">${icon(danger?'bin':'refresh')}</div>
      <h2 id="confirmTitle">${esc(title)}</h2><p>${esc(body)}</p>
      <div class="sheet-actions"><button autofocus class="btn btn-text" data-dialog-action="cancel">取消</button>
      <button class="btn ${danger?'btn-danger':'btn-filled'}" data-dialog-action="confirm">${esc(confirmLabel)}</button></div></div>`;
  }
  function writer(state) {
    const w=state.writing, card=state.cards[w.key];
    const cover=!state.revealed && card.masks.length ? maskLayer(card.masks) : '';
    return `<div class="page-wrap writer-page"><section class="writer-shell">
      <div class="writer-top"><button class="btn btn-text" data-action="exit-writing">${icon('left')}返回</button>
      <div class="writer-heading"><h1>手写重做</h1><p title="${esc(w.key)}">${esc(labelOf(w.key))}</p></div>
      <button class="btn btn-filled btn-save" data-action="save-ink" ${state.saving?'disabled':''}>${icon('check')}${state.saving?'保存中…':'保存过程'}</button></div>
      ${card.ink?`<div class="writer-existing">${icon('info')}保存将更新已有过程，返回可保留原来的过程。</div>`:''}
      <div class="writer-canvas-wrap" id="writer-wrap"><div class="writer-frame" id="writer-frame">
        <img class="writer-base" src="${esc(StorageBridge.url(w.key,'image'))}" alt="原题，作为手写底图" draggable="false">${cover}<canvas id="writing-canvas" aria-label="红笔手写画布，支持触控笔压感、手指和鼠标"></canvas></div></div>
      <div class="writer-dock"><div class="writer-note">${icon('hand')}<span>在题图上书写，橡皮只擦除笔迹。</span></div>
        <div class="writer-controls"><div class="segmented" role="group" aria-label="画笔工具">
          <button data-action="writer-tool" data-tool="pen" aria-pressed="true" aria-label="红笔">${icon('pen')}红笔</button>
          <button data-action="writer-tool" data-tool="eraser" aria-pressed="false" aria-label="橡皮">${icon('eraser')}橡皮</button></div>
          <button class="btn btn-text" data-action="writer-undo" title="撤销 (Ctrl + Z)">${icon('undo')}撤销</button>
          <button class="btn btn-text danger" data-action="writer-clear">${icon('bin')}清空</button>
        </div></div>
    </section></div>`;
  }
  return {esc,labelOf,longDate,rail,mobileHeader,motionDescription,motionControl,themeControl,header,home,review,
    library,libraryResults,stats,settings,maskDialog,previewDialog,confirmDialog,imageViewer,writer};
})();
