'use strict';
(() => {
  const $header = document.getElementById('header');
  const $rail = document.getElementById('rail');
  const $main = document.getElementById('main');
  const $mobile = document.getElementById('mobile-top');
  const $scrim = document.getElementById('nav-scrim');
  const narrow = matchMedia('(max-width: 699px)');
  const $page = document.getElementById('page');
  const $dialog = document.getElementById('dialog');
  const $confirm = document.getElementById('confirm-dialog');
  const $viewer = document.getElementById('viewer');
  const $snack = document.getElementById('snack');
  const $drop = document.getElementById('drop');
  const $files = document.getElementById('files');
  const state = {
    page:'review', cards:{}, limit:20, root:'', round:null, revealed:false, view:'question',
    busy:false, importing:false, libraryQuery:'', writing:null, writer:null, preview:null,
    mask:null, confirmAction:null, saving:false, settingBusy:false, snack:null, booted:false,
    sync:{connection:null,draft:{address:'',username:'',password:'',allowPlain:false},editing:false,auto:false,busy:false,error:null,pending:null,lastAt:0,nextAt:0,failures:0}
  };
  let snackTimer = 0, scanBusy = false;
  let displayedDay = Review.date();
  const errorText = error => typeof error === 'string' ? error : (error && error.message ? error.message : '操作没有完成，请重试。');
  let railHtml = '', headerHtml = '';
  function renderRail() {
    const html = Views.rail(state);
    if (html !== railHtml) $rail.innerHTML = railHtml = html;
  }
  function toggleMenu(open,restore = true) {
    const shown = narrow.matches && open;
    const trigger = $mobile.querySelector('[data-action="menu"]');
    $scrim.hidden = !shown;
    $rail.classList.toggle('open',shown);
    $rail.inert = narrow.matches && !shown;
    $main.inert = $mobile.inert = $snack.inert = shown;
    trigger.setAttribute('aria-expanded',String(shown));
    if (shown) $rail.querySelector('[aria-current]')?.focus({preventScroll:true});
    else if (restore && narrow.matches) trigger.focus({preventScroll:true});
  }
  function syncAppearance() {
    // Keep the live drawing canvas, search field and scroll position intact.
    railHtml = '';
    for (const button of document.querySelectorAll('.rail-switch, .art-switch')) {
      const markup = button.dataset.action === 'theme' ? Views.themeControl() : Views.motionControl(button.className);
      const template = document.createElement('template');
      template.innerHTML = markup;
      const next = template.content.firstElementChild;
      for (const key of ['title','aria-label','aria-checked']) button.setAttribute(key,next.getAttribute(key));
      button.disabled = next.disabled;
      button.innerHTML = next.innerHTML;
    }
    document.querySelectorAll('[data-theme-choice]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.themeChoice===Appearance.theme)));
    const motion = document.querySelector('.motion-switch');
    if (motion) {
      motion.setAttribute('aria-checked',String(Appearance.playing));
      motion.disabled = Appearance.reduced;
      document.querySelector('.motion-note').textContent = Views.motionDescription();
    }
  }
  function renderHeader() {
    const text = Views.header(state);
    $header.hidden = !text;
    if (headerHtml !== text) $header.innerHTML = headerHtml = text;
    $main.dataset.page = state.writing ? 'writing' : state.page === 'review' && text ? 'study' : state.page;
    $mobile.querySelector('.mobile-add').hidden = $main.dataset.page !== 'study';
    document.querySelectorAll('[data-action="pick-files"],[data-action="paste"],[data-action="sample"]').forEach(button=>button.disabled=state.importing);
  }
  function renderChrome() { renderRail(); renderHeader(); }
  function renderPage() {
    if (state.writing) {
      $page.innerHTML = Views.writer(state);
      mountWriter();
      return;
    }
    $page.innerHTML = Views[state.page](state);
    const password = document.getElementById('sync-password');
    if (password) password.value = state.sync.draft.password;
    bindSwipe();
    fitMedia();
  }
  function renderAll(resetScroll = false) {
    const previous = $main.dataset.page;
    renderChrome();
    renderPage();
    if (resetScroll || previous !== $main.dataset.page) $main.scrollTop = $page.scrollTop = 0;
    placeSnack();
  }
  function renderSnack() {
    if (!state.snack) { $snack.hidden = true; $snack.innerHTML = ''; return; }
    $snack.hidden = false;
    $snack.innerHTML = '<span class="snack-text">' + Views.esc(state.snack.message) + '</span>'
      + (state.snack.actionLabel ? '<button class="snack-action" data-action="snack-action">' + Views.esc(state.snack.actionLabel) + '</button>' : '');
    placeSnack();
  }
  function placeSnack() {
    if ($snack.hidden) return;
    const progress = $header.querySelector('.round-panel');
    // Keep transient feedback away from the question, the handwriting and the grade buttons.
    const host = progress || (narrow.matches && $page.querySelector('.complete-art'));
    $snack.style.removeProperty('--anchor-x');
    $snack.style.removeProperty('--anchor-y');
    if (!host) return;
    const rect = host.getBoundingClientRect();
    const x = rect.width >= $snack.offsetWidth + 12 ? rect.left + rect.width / 2 : innerWidth/2;
    const y = progress ? rect.top + (rect.height - $snack.offsetHeight)/2 : rect.bottom - $snack.offsetHeight - 10;
    $snack.style.setProperty('--anchor-x',x+'px');
    $snack.style.setProperty('--anchor-y',Math.min(innerHeight-8-$snack.offsetHeight,Math.max(6,y))+'px');
  }
  function fitOneFrame(frame, host, ratio) {
    if (!frame || !host) return;
    const style = getComputedStyle(host);
    const availWidth = Math.max(40, host.clientWidth - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight));
    const availHeight = Math.max(40, host.clientHeight - parseFloat(style.paddingTop) - parseFloat(style.paddingBottom));
    const width = Math.min(availWidth, availHeight * ratio), height = width / ratio;
    frame.style.width = Math.max(1,Math.floor(width)) + 'px';
    frame.style.height = Math.max(1,Math.floor(height)) + 'px';
  }
  function fitMedia() {
    document.querySelectorAll('.stage-media').forEach(stage => {
      const ratio = parseFloat(stage.style.getPropertyValue('--ratio'));
      if (!Number.isFinite(ratio) || ratio <= 0) return;
      const frames = stage.classList.contains('compare-mode') ? stage.querySelectorAll('.compare-pane') : [stage];
      frames.forEach(host => fitOneFrame(host.querySelector('.image-frame'), host, ratio));
    });
    const preview = document.querySelector('.preview-stage');
    if (preview) fitOneFrame(preview.querySelector('.image-frame'), preview, parseFloat(preview.style.getPropertyValue('--ratio')));
    const mask = document.querySelector('.mask-frame');
    if (mask) fitOneFrame(mask, mask.parentElement, parseFloat(mask.style.getPropertyValue('--ratio')));
  }
  function hideSnack() {
    clearTimeout(snackTimer);
    state.snack = null;
    renderSnack();
  }
  function showSnack(message, options = {}) {
    clearTimeout(snackTimer);
    state.snack = {message, actionLabel:options.actionLabel, onAction:options.onAction};
    renderSnack();
    snackTimer = setTimeout(hideSnack, options.duration || 4600);
  }

  async function loadCards(showAlerts) {
    const snapshot = await StorageBridge.load();
    state.cards = snapshot.cards || {};
    state.limit = snapshot.limit || 20;
    state.root = snapshot.root || '';
    if (!state.round) {
      const today = Review.date();
      if (Review.due(state.cards, today).length) state.round = Review.start(state.cards, state.limit, today);
    }
    if (showAlerts && snapshot.alerts && snapshot.alerts.length) showSnack(snapshot.alerts.join(' '), {duration:7500});
  }
  function renderFatal(error) {
    state.booted = false;
    $header.hidden = false;
    $header.innerHTML = headerHtml = '';
    $page.innerHTML = '<div class="review-error"><span class="file-medallion">' + icon('folder') + '</span><h2>暂时打不开题库</h2><p>' + Views.esc(errorText(error)) + '</p>'
      + '<div style="display:flex;flex-wrap:wrap;justify-content:center;gap:8px"><button class="btn btn-filled" data-action="retry-load">' + icon('refresh') + '再试一次</button>'
      + (StorageBridge.native ? '<button class="btn btn-outline" data-action="open-folder" data-folder="root">' + icon('folder') + '打开资料夹</button>' : '') + '</div></div>';
  }
  async function retryLoad() {
    $header.hidden = false;
    $header.innerHTML = headerHtml = '';
    $page.innerHTML = '<div class="loading" role="status"><div style="text-align:center"><div class="spinner" style="margin:0 auto 12px"></div>正在打开本地题库…</div></div>';
    try {
      await loadCards(true);
      displayedDay = Review.date();
      state.booted = true;
      renderAll(true);
    } catch (error) { renderFatal(error); }
  }

  function refreshDay() {
    const today = Review.date();
    if (today === displayedDay || !state.booted || state.busy || state.importing || state.settingBusy) return;
    displayedDay = today;
    // An unfinished round and its canvas must survive midnight or resume from sleep.
    const active = state.round && state.round.queue.length > 0;
    if (!active) {
      const next = Review.start(state.cards, state.limit, today);
      state.round = next.total ? next : null;
      state.revealed = false;
      state.view = 'question';
    }
    renderChrome();
    if (state.writing || (active && state.page === 'review')) return;
    if (state.page === 'library') {
      const host = document.getElementById('library-grid-host');
      if (host) host.innerHTML = Views.libraryResults(state);
    } else if (state.page !== 'settings') renderPage();
    placeSnack();
  }

  function summarize(output, inputCount) {
    const parts = [];
    if (output.added.length) parts.push('收入 ' + output.added.length + ' 张题图');
    if (output.duplicates) parts.push(output.duplicates === 1 ? '这张已经在库里了' : '有 ' + output.duplicates + ' 张已经在库里了');
    if (output.errors.length) parts.push(output.errors[0] + (output.errors.length > 1 ? '（另有 ' + (output.errors.length-1) + ' 个问题）' : ''));
    if (!parts.length) parts.push(inputCount && inputCount > 0 ? '没有新的题图' : '操作完成');
    return parts.join(' · ');
  }
  async function refreshAfterChange() {
    const empty = !Object.keys(state.cards).length;
    await loadCards(false);
    if (state.page==='home' && empty && state.round) state.page = 'review';
    syncSoon();
    if (state.writing) { renderChrome(); return; }
    if (state.page === 'library' && document.activeElement && document.activeElement.id === 'library-search') {
      const host = document.getElementById('library-grid-host');
      if (host) host.innerHTML = Views.libraryResults(state);
      renderRail();
      return;
    }
    renderAll(false);
  }
  async function importFiles(fileList) {
    if (state.importing) return;
    const files = Array.from(fileList || []);
    if (!files.length) return;
    state.importing = true;
    renderChrome();
    const output = {added:[], duplicates:0, errors:[]};
    for (const file of files) {
      try {
        const result = await StorageBridge.add(file);
        output.added.push(...result.added);
        output.duplicates += result.duplicates;
        output.errors.push(...result.errors);
      } catch (error) { output.errors.push((file.name || '图片') + ' · ' + errorText(error)); }
    }
    state.importing = false;
    try { if (output.added.length) await refreshAfterChange(); else renderChrome(); }
    catch (error) { output.errors.push(errorText(error)); renderChrome(); }
    showSnack(summarize(output, files.length), {duration:output.errors.length ? 7500 : 4300});
  }
  async function importSample() {
    if (state.importing) return;
    try { await importFiles([await StorageBridge.sample()]); }
    catch (error) { showSnack('示例生成失败：' + errorText(error)); }
  }
  async function pasteFromClipboard() {
    if (state.importing) return;
    state.importing = true;
    renderChrome();
    try {
      const output = await StorageBridge.paste();
      state.importing = false;
      if (output.added.length) await refreshAfterChange(); else renderChrome();
      showSnack(summarize(output, 1), {duration:4300});
    } catch (error) {
      state.importing = false;
      renderChrome();
      showSnack(errorText(error), {duration:5200});
    }
  }
  async function importPaths(paths) {
    if (state.importing || !paths.length) return;
    state.importing = true;
    renderChrome();
    try {
      const output = await StorageBridge.paths(paths);
      state.importing = false;
      if (output.added.length) await refreshAfterChange(); else renderChrome();
      showSnack(summarize(output, paths.length), {duration:output.errors.length ? 7000 : 4300});
    } catch (error) { state.importing = false; renderChrome(); showSnack(errorText(error)); }
  }
  async function pollInbox() {
    if (!StorageBridge.native || !state.booted || scanBusy || state.busy || state.importing) return;
    scanBusy = true;
    try {
      const output = await StorageBridge.scan();
      if (output.added.length || output.duplicates || output.errors.length) {
        if (output.added.length) await refreshAfterChange();
        showSnack('收件箱 · ' + summarize(output, 1), {duration:output.errors.length ? 7000 : 4400});
      }
    } catch (error) { showSnack('收件箱暂时无法读取：' + errorText(error)); }
    finally { scanBusy = false; }
  }
  async function openFolder(inbox) {
    if (!StorageBridge.native) { showSnack('桌面版中可直接打开本机资料夹。'); return; }
    try { await StorageBridge.folder(inbox); }
    catch (error) { showSnack(errorText(error)); }
  }

  const SYNC_AUTO_KEY='celinium.sync.auto', SYNC_LAST_KEY='celinium.sync.lastAt';
  let syncLoaded=false;
  const syncFields=connection=>({address:connection.address||'',username:connection.username||'',password:'',allowPlain:!!connection.allowPlain});
  function syncSoon(delay=3500) {
    const s=state.sync;
    if(!StorageBridge.native || !s.auto || !s.connection || s.busy || s.pending || s.failures) return;
    const target=Date.now()+delay;
    s.nextAt=Math.min(s.nextAt||target,target);
  }
  function syncSummary(report) {
    const parts=[];
    if(report.uploaded) parts.push('上传 '+report.uploaded+' 项');
    if(report.downloaded) parts.push('接收 '+report.downloaded+' 项');
    if(report.removed) parts.push('移除 '+report.removed+' 项');
    if(!parts.length) return report.created?'已创建同步题库，各端一致。':'已是最新，没有需要传输的修改。';
    return '同步完成：'+parts.join('，')+'。';
  }
  async function initSync() {
    if(!StorageBridge.native || syncLoaded) return;
    syncLoaded=true;
    const s=state.sync;
    s.auto=localStorage.getItem(SYNC_AUTO_KEY)==='1';
    s.lastAt=Number(localStorage.getItem(SYNC_LAST_KEY))||0;
    try {
      const saved=await StorageBridge.syncLoad();
      if(saved){ s.connection=saved; s.draft=syncFields(saved); }
      else s.auto=false;
    } catch(error) { s.error=errorText(error); s.auto=false; }
    s.nextAt=s.connection&&s.auto?Date.now()+4500:0;
    if(s.connection) syncSoon(4500);
  }
  async function refreshAfterSync() {
    const old=state.round;
    await loadCards(false);
    state.round=Review.afterSync(old,state.cards,state.limit);
    if(state.page==='home' && Object.keys(state.cards).length) state.page='review';
    state.lastUndo=null;
    state.revealed=false;
    state.view='question';
    StorageBridge.bumpRevision();
  }
  function syncingWouldInterrupt() {
    return state.busy || state.importing || state.settingBusy || state.saving || state.writing || state.mask ||
      $confirm.open || $dialog.open || $viewer.open;
  }
  async function runSync(connection, resolution='', token='', automatic=false) {
    const s=state.sync;
    if(!StorageBridge.native || s.busy) return;
    if(syncingWouldInterrupt()) {
      if(!automatic) showSnack('请先完成当前操作，再同步。');
      return;
    }
    const wire={address:connection.address,username:connection.username||'',password:connection.password??null,allowPlain:!!connection.allowPlain};
    s.busy=true; s.error=null;
    if(state.page==='settings') renderAll(false);
    let applying=false,refresh=false;
    try {
      const {report,ticket}=await StorageBridge.syncNow(wire,{library:connection.library||'',resolution,token});
      if(report.conflicts.length){
        s.pending={connection:{...wire,library:report.library},token:report.token,messages:report.conflicts};
        s.failures=0;
        showSnack('同步发现 '+report.conflicts.length+' 个冲突，请选择保留哪份。',{actionLabel:'处理',onAction:()=>navigate('settings'),duration:11000});
        return;
      }
      if(syncingWouldInterrupt()) {
        await StorageBridge.syncFinish(ticket,false);
        s.nextAt=Date.now()+2500;
        if(!automatic) showSnack('当前操作结束后，请再同步一次。');
        return;
      }
      // Do not interrupt an edit that began during network I/O. Lock only for
      // the local commit and refresh, and leave a quiet poll out of the UI.
      applying=state.busy=true;
      const saveError=await StorageBridge.syncFinish(ticket,true);
      s.pending=null; s.error=saveError;
      const hasPassword=wire.password===null?!!s.connection?.hasPassword:!!wire.password;
      s.connection=saveError?null:{address:wire.address,username:wire.username,allowPlain:wire.allowPlain,library:report.library,hasPassword};
      s.editing=false;
      s.draft=syncFields(wire);
      if(saveError) s.auto=false;
      s.lastAt=Date.now(); s.nextAt=s.lastAt+30000; s.failures=0;
      localStorage.setItem(SYNC_LAST_KEY,String(s.lastAt)); localStorage.setItem(SYNC_AUTO_KEY,s.auto?'1':'0');
      if(report.downloaded || report.removed) {
        await refreshAfterSync();
        refresh=true;
      }
      if(saveError) showSnack('已同步，但连接设置未能保存。'+saveError,{duration:6500});
      else if(!automatic || refresh) showSnack(syncSummary(report),{duration:4700});
    } catch(error) {
      s.error=errorText(error); s.failures++;
      const wait=/同步期间题库有变化/.test(s.error)?2500:Math.min(300000,5000*2**Math.min(s.failures-1,6));
      s.nextAt=Date.now()+wait;
      if(!automatic || s.failures===1) showSnack((automatic?'自动同步暂时失败，将稍后重试。':'同步没有完成。')+s.error,{duration:6500});
    } finally {
      if(applying) state.busy=false;
      s.busy=false;
      if(refresh || state.page==='settings') renderAll(false);
    }
  }
  function autoSyncTick() {
    const s=state.sync;
    if(!StorageBridge.native || !s.auto || !s.connection || s.busy || s.pending || s.editing || !state.booted) return;
    if(syncingWouldInterrupt() || Date.now() < s.nextAt) return;
    runSync(s.connection,'','',true);
  }
  function readSyncDraft() {
    const value=id=>document.getElementById(id)?.value ?? '';
    state.sync.draft={address:value('sync-address').trim(),username:value('sync-username'),password:value('sync-password'),allowPlain:!!document.getElementById('sync-allow-plain')?.checked};
    return state.sync.draft;
  }
  function startRound(resetScroll = true) {
    const today = Review.date();
    const next = Review.start(state.cards, state.limit, today);
    state.round = next.total ? next : null;
    state.revealed = false;
    state.view = 'question';
    renderAll(resetScroll);
  }
  function revealCard() {
    if (!state.round || state.busy || state.revealed || state.round.done.length >= state.round.total || !state.round.queue.length) return;
    if (!state.snack?.onAction) hideSnack();
    state.revealed = true;
    state.view = 'question';
    renderAll(false);
  }
  function navigateRound(delta) {
    if (!state.round || state.busy || state.writing) return;
    const length = state.round.queue.length;
    if (length <= 1) return;
    state.round.index = (state.round.index + delta + length) % length;
    state.revealed = false;
    state.view = 'question';
    renderAll(false);
  }
  async function gradeCard(grade) {
    if (!state.round || state.busy || !state.revealed || !['again','good','easy'].includes(grade)) return;
    const key = state.round.queue[state.round.index], card = state.cards[key];
    if (!card) { showSnack('题目已不存在，请重新安排本轮。'); return; }
    const progress = Review.rate(card, grade, Review.date());
    const before = {key, progress:Review.progress(card), round:structuredClone(state.round)};
    state.busy = true;
    document.querySelectorAll('.grade-btn').forEach(button => { button.disabled = true; });
    try {
      await StorageBridge.update(key, {progress});
      state.cards[key] = {...card, ...progress};
      state.round = Review.next(state.round, grade);
      state.revealed = false;
      state.view = 'question';
      state.busy = false;
      syncSoon();
      state.lastUndo = before;
      renderAll(false);
      const name = grade === 'again' ? (state.round.queue.includes(key)?'忘了，已放回队尾':'已记下，下轮再练') : grade === 'good' ? '还行，已安排下次复习' : '熟了，已安排下次复习';
      showSnack(name, {actionLabel:'撤销', onAction:undoGrade, duration:7000});
    } catch (error) {
      state.busy = false;
      document.querySelectorAll('.grade-btn').forEach(button => { button.disabled = false; });
      showSnack('评分没有保存：' + errorText(error), {duration:5200});
    }
  }
  async function undoGrade() {
    if (state.busy || !state.lastUndo) return;
    const undo = state.lastUndo;
    state.lastUndo = null;
    state.busy = true;
    try {
      await StorageBridge.update(undo.key, {progress:undo.progress});
      if (state.cards[undo.key]) state.cards[undo.key] = {...state.cards[undo.key], ...undo.progress};
      state.round = undo.round;
      state.revealed = true;
      state.view = 'question';
      state.page = 'review';
      state.writing = null;
      state.busy = false;
      syncSoon();
      renderAll(true);
      showSnack('已撤销评分，回到这道题。', {duration:3000});
    } catch (error) { state.lastUndo = undo; state.busy = false; showSnack('撤销失败：' + errorText(error)); }
  }

  function disposeWriter() { if (state.writer) { try { state.writer.dispose(); } catch (_) {} } state.writer = null; }
  function leaveWriting() {
    disposeWriter();
    state.writing = null;
    state.saving = false;
    state.page = 'review';
    renderAll(true);
  }
  function enterWriting() {
    if (!state.round || state.busy) return;
    const key = state.round.queue[state.round.index];
    if (!key || !state.cards[key]) { showSnack('题目已不存在，请重新安排本轮。'); return; }
    // Keep the reveal state and selected view until a new process is saved.
    state.writing = {key};
    hideSnack();
    renderAll(true);
  }
  function exitWriting() {
    if (!state.writing || state.saving) return;
    if (state.writer && state.writer.dirty) {
      askConfirm('放弃这次书写？', '这次的笔迹还没有保存，离开后会丢失。', '放弃书写', true, leaveWriting);
      return;
    }
    leaveWriting();
  }
  function fitWriter() {
    const wrap = document.getElementById('writer-wrap'), frame = document.getElementById('writer-frame');
    if (!wrap || !frame || !state.writing) return;
    const card = state.cards[state.writing.key];
    fitOneFrame(frame,wrap,card.width / card.height);
  }
  function mountWriter() {
    disposeWriter();
    fitWriter();
    const canvas = document.getElementById('writing-canvas'), card = state.cards[state.writing.key];
    if (!canvas || !card) return;
    state.writer = createWriter(canvas, card, false, null, message => showSnack(message));
    state.writer.tool('pen');
  }
  function setWriterTool(tool) {
    if (!state.writer || !['pen','eraser'].includes(tool)) return;
    state.writer.tool(tool);
    document.querySelectorAll('[data-action="writer-tool"]').forEach(button => button.setAttribute('aria-pressed', String(button.dataset.tool === tool)));
  }
  async function saveInk() {
    if (!state.writing || !state.writer || state.saving) return;
    if (!state.writer.ready) { showSnack('画布还在准备，请稍等一下。'); return; }
    if (!state.writer.dirty) { showSnack('先在题图上写下过程，再保存。'); return; }
    const writing = state.writing, writer = state.writer;
    const button = document.querySelector('[data-action="save-ink"]');
    state.saving = true;
    $page.inert = true;
    if (button) { button.disabled = true; button.innerHTML = icon('check') + '保存中…'; }
    try {
      const blob = await writer.blob();
      if (!blob) throw new Error('画布导出失败');
      const filename = await StorageBridge.saveInk(writing.key, state.cards[writing.key], blob);
      if (state.cards[writing.key]) state.cards[writing.key].ink = filename;
      disposeWriter();
      state.writing = null;
      state.saving = false;
      syncSoon();
      $page.inert = false;
      state.revealed = true;
      state.view = 'process';
      state.page = 'review';
      renderAll(true);
      showSnack('过程已保存，正在查看「我的过程」。', {duration:4200});
    } catch (error) {
      state.saving = false;
      $page.inert = false;
      if (button) { button.disabled = false; button.innerHTML = icon('check') + '保存过程'; }
      showSnack('没有保存成功：' + errorText(error), {duration:5600});
    }
  }

  function openCardPreview(name, view = 'question') {
    const card = state.cards[name];
    if (!card) return;
    state.preview = {name, view:view === 'process' && card.ink ? 'process' : 'question'};
    $dialog.innerHTML = Views.previewDialog(name, card, state.preview.view);
    if (!$dialog.open) $dialog.showModal();
    fitMedia();
  }
  const magnifications = [1,1.5,2,3,4,6];
  let zoomIndex = 0;
  let viewerObserver;
  function sizeViewer(pan,x=.5,y=.5) {
    const image = pan.querySelector('img');
    const ratio = image.naturalWidth / image.naturalHeight;
    if (!Number.isFinite(ratio) || ratio<=0) return;
    const fit = Math.min(pan.offsetWidth,pan.offsetHeight*ratio);
    const width = Math.max(1,Math.floor(fit*magnifications[zoomIndex]));
    image.style.width = width+'px';
    image.style.height = Math.max(1,Math.floor(width/ratio))+'px';
    pan.scrollLeft = x * pan.scrollWidth - pan.clientWidth / 2;
    pan.scrollTop = y * pan.scrollHeight - pan.clientHeight / 2;
  }
  function zoomImage(index) {
    const pan = $viewer.querySelector('.viewer-pan');
    if (!pan) return;
    const x = (pan.scrollLeft + pan.clientWidth / 2) / pan.scrollWidth;
    const y = (pan.scrollTop + pan.clientHeight / 2) / pan.scrollHeight;
    zoomIndex = Math.max(0, Math.min(index, magnifications.length-1));
    const percent = magnifications[zoomIndex]*100+'%';
    pan.classList.toggle('zoomed',zoomIndex>0);
    $viewer.querySelector('output').textContent = percent;
    $viewer.querySelector('[data-action="zoom-out"]').disabled = zoomIndex===0;
    $viewer.querySelector('[data-action="zoom-in"]').disabled = zoomIndex===magnifications.length-1;
    sizeViewer(pan,x,y);
  }
  function openViewer(frame) {
    const img = frame.querySelector('img');
    if (!img || !frame.closest('.preview-stage,.study-card.revealed')) return;
    $viewer.innerHTML = Views.imageViewer(img.src,img.alt);
    $viewer.showModal();
    const pan = $viewer.querySelector('.viewer-pan');
    pan.querySelector('img').onload = () => sizeViewer(pan);
    viewerObserver = new ResizeObserver(()=>sizeViewer(pan));
    viewerObserver.observe(pan,{box:'border-box'});
    zoomImage(0);
    let drag;
    pan.onpointerdown = event => {
      if (event.button!==0 || !event.isPrimary || event.pointerType==='touch' || !zoomIndex) return;
      pan.setPointerCapture(event.pointerId);
      drag = {id:event.pointerId, x:event.clientX+pan.scrollLeft, y:event.clientY+pan.scrollTop};
    };
    pan.onpointermove = event => {
      if (drag?.id!==event.pointerId) return;
      pan.scrollLeft = drag.x-event.clientX;
      pan.scrollTop = drag.y-event.clientY;
    };
    pan.onlostpointercapture = () => { drag = null; };
    pan.ondblclick = () => zoomImage(zoomIndex?0:2);
  }
  $viewer.addEventListener('close',()=>{
    viewerObserver?.disconnect();
    $viewer.replaceChildren();
  });
  function askConfirm(title, body, label, danger, action) {
    if ($confirm.open) return;
    state.confirmAction = action;
    $confirm.innerHTML = Views.confirmDialog(title, body, label, danger);
    $confirm.showModal();
  }
  function closeConfirm() {
    state.confirmAction = null;
    $confirm.close();
    $confirm.replaceChildren();
  }
  $confirm.addEventListener('cancel', event => { event.preventDefault(); closeConfirm(); });
  $confirm.addEventListener('click', event => { if (event.target === $confirm) closeConfirm(); });
  function closeDialog() {
    $dialog.close();
    state.mask?.writer?.dispose();
    state.mask = null;
    state.preview = null;
    $dialog.replaceChildren();
  }
  function dismissDialog() {
    if (state.mask?.saving) return;
    if (state.mask?.writer?.dirty) {
      askConfirm('放弃遮挡修改？', '刚才调整的遮挡还没有保存。', '放弃修改', true, closeDialog);
    } else closeDialog();
  }
  $dialog.addEventListener('cancel', event => { event.preventDefault(); dismissDialog(); });
  $dialog.addEventListener('click', event => { if (event.target === $dialog) dismissDialog(); });

  async function deleteCard(name) {
    const label = Views.labelOf(name);
    askConfirm('删除「' + label + '」？', '这张题图、缩略图、复习进度和保存的手写过程都会一起删除，之后无法恢复。', '删除题图', true, async () => {
      try {
        await StorageBridge.remove(name);
        state.round = null;
        state.lastUndo = null;
        await refreshAfterChange();
        const dueCount = Review.due(state.cards, Review.date()).length;
        if (dueCount && !state.round) state.round = Review.start(state.cards, state.limit, Review.date());
        renderAll(false);
        showSnack('已删除「' + label + '」。');
      } catch (error) { showSnack('删除失败：' + errorText(error)); }
    });
  }
  function openMaskEditor() {
    if (!state.round || state.busy) return;
    const key = state.round.queue[state.round.index], card = state.cards[key];
    if (!card) return;
    state.mask = {key, writer:null};
    $dialog.innerHTML = Views.maskDialog(key, card);
    if (!$dialog.open) $dialog.showModal();
    fitMedia();
    requestAnimationFrame(() => {
      if (!state.mask || state.mask.key !== key || $dialog.open === false) return;
      const canvas = document.getElementById('mask-canvas');
      if (!canvas) return;
      state.mask.writer = createWriter(canvas, card, true, null, maskMessage);
    });
  }
  function maskMessage(message) {
    const note = $dialog.querySelector('.mask-instructions');
    if (note) note.textContent = message;
  }
  async function saveMasks() {
    const mask = state.mask;
    if (mask?.saving) return;
    if (!mask?.writer?.ready) { maskMessage('请完成当前操作后再保存。'); return; }
    const masks = mask.writer.masks(), card = state.cards[mask.key];
    if (!card) { closeDialog(); return; }
    mask.saving = true;
    $dialog.querySelector('.mask-sheet').inert = true;
    try {
      await StorageBridge.update(mask.key, {masks});
      state.cards[mask.key].masks = masks;
      closeDialog();
      state.revealed = false;
      state.view = 'question';
      syncSoon();
      renderAll(true);
      showSnack(masks.length ? '已保存 ' + masks.length + ' 块局部遮挡，下次出题会遮在这里。' : '已恢复整张模糊。');
    } catch (error) {
      mask.saving = false;
      const sheet = $dialog.querySelector('.mask-sheet');
      if (sheet) sheet.inert = false;
      maskMessage('遮挡没有保存：' + errorText(error));
    }
  }
  async function handleDialogAction(action, element) {
    if ($confirm.open) {
      const run = action === 'confirm' && state.confirmAction;
      closeConfirm();
      if (run) await run();
      return;
    }
    if (action === 'cancel') { dismissDialog(); return; }
    if (action === 'preview-view') {
      if (!state.preview) return;
      state.preview.view = element.dataset.view === 'process' ? 'process' : 'question';
      $dialog.innerHTML = Views.previewDialog(state.preview.name, state.cards[state.preview.name], state.preview.view);
      fitMedia();
      $dialog.querySelector('[aria-pressed="true"]')?.focus({preventScroll:true});
      return;
    }
    if (action === 'mask-undo') { if (state.mask && state.mask.writer) state.mask.writer.undo(); return; }
    if (action === 'mask-reset') { if (state.mask && state.mask.writer) state.mask.writer.clear(); return; }
    if (action === 'mask-save') { await saveMasks(); }
  }

  async function changeLimit(value, notify) {
    const next = Math.max(1, Math.min(200, Math.round(Number(value))));
    if (!Number.isFinite(next) || state.settingBusy) return;
    if (next === state.limit) { syncLimitUi(); return; }
    state.settingBusy = true;
    try {
      await StorageBridge.limit(next);
      state.limit = next;
      state.settingBusy = false;
      if (state.page === 'settings' && !state.writing) syncLimitUi();
      if (notify) showSnack('每轮最多 ' + next + ' 张，已保存。', {duration:2600});
    } catch (error) { state.settingBusy = false; syncLimitUi(); showSnack('设置没有保存：' + errorText(error)); }
  }
  function syncLimitUi() {
    const output = document.getElementById('limit-value'), range = document.getElementById('limit-range');
    if (output) output.textContent = state.limit;
    if (range) {
      range.value = state.limit;
      range.parentElement.style.setProperty('--fraction',(state.limit-1)/199);
    }
    document.querySelectorAll('[data-action="limit-step"]').forEach(button => {
      button.disabled = (Number(button.dataset.delta) < 0 && state.limit <= 1) || (Number(button.dataset.delta) > 0 && state.limit >= 200);
    });
  }
  async function navigate(page, search = false) {
    if (!state.booted || !['home','review','library','stats','settings'].includes(page) || state.busy) return;
    const go = () => {
      if (state.writing) { disposeWriter(); state.writing = null; state.saving = false; }
      if (state.snack && !state.snack.onAction) hideSnack();
      if (state.page==='settings' && page!=='settings' && !state.sync.busy) {
        state.sync.editing=false;
        state.sync.draft=syncFields(state.sync.connection||{});
      }
      state.page = page;
      renderAll(true);
      if (search) {
        const input = document.getElementById('library-search');
        input.focus();
        input.select();
      } else $page.focus({preventScroll:true});
    };
    if (state.writing) {
      if (state.saving) return;
      if (state.writer && state.writer.dirty) {
        askConfirm('放弃这次书写？', '这次的笔迹还没有保存，离开后会丢失。', '放弃并离开', true, go);
        return;
      }
    }
    go();
  }
  async function handleAction(action, element) {
    if (!$scrim.hidden && (action==='go' || action==='search')) toggleMenu(false,false);
    switch (action) {
      case 'go': await navigate(element.dataset.page); break;
      case 'resume':
        if (state.round && state.round.done.length<state.round.total) await navigate('review');
        else { state.page='review'; startRound(); }
        break;
      case 'menu': toggleMenu(true); break;
      case 'close-menu': toggleMenu(false); break;
      case 'search': await navigate('library',true); break;
      case 'theme': Appearance.setTheme(Appearance.isDark?'light':'dark'); break;
      case 'set-theme': Appearance.setTheme(element.dataset.themeChoice); break;
      case 'motion': Appearance.toggleMotion(); break;
      case 'retry-load': await retryLoad(); break;
      case 'pick-files': if (!state.importing) { $files.value = ''; $files.click(); } break;
      case 'paste': await pasteFromClipboard(); break;
      case 'sample': await importSample(); break;
      case 'open-inbox': await openFolder(true); break;
      case 'open-folder': await openFolder(element.dataset.folder === 'inbox'); break;
      case 'snack-action': { const run = state.snack && state.snack.onAction; hideSnack(); if (run) await run(); break; }
      case 'reveal': revealCard(); break;
      case 'grade': await gradeCard(element.dataset.grade); break;
      case 'round-prev': navigateRound(-1); break;
      case 'round-next': navigateRound(1); break;
      case 'start-round': startRound(true); break;
      case 'reset-round': state.round = null; startRound(true); break;
      case 'set-view':
        if (state.revealed && state.round && state.cards[state.round.queue[state.round.index]]?.ink) {
          if (!state.snack?.onAction) hideSnack();
          state.view = element.dataset.view;
          renderPage();
          $page.querySelector('.view-tabs [aria-pressed="true"]')?.focus({preventScroll:true});
        }
        break;
      case 'redo': enterWriting(); break;
      case 'exit-writing': exitWriting(); break;
      case 'writer-tool': setWriterTool(element.dataset.tool); break;
      case 'writer-undo': if (state.writer) state.writer.undo(); break;
      case 'writer-clear': if (state.writer) state.writer.clear(); break;
      case 'save-ink': await saveInk(); break;
      case 'edit-masks': openMaskEditor(); break;
      case 'preview': openCardPreview(element.dataset.name, 'question'); break;
      case 'zoom': openViewer(element); break;
      case 'zoom-in': zoomImage(zoomIndex+1); break;
      case 'zoom-out': zoomImage(zoomIndex-1); break;
      case 'zoom-reset': zoomImage(0); break;
      case 'zoom-close': $viewer.close(); break;
      case 'delete': await deleteCard(element.dataset.name); break;
      case 'clear-search': state.libraryQuery = ''; renderPage(); { const input = document.getElementById('library-search'); if (input) input.focus(); } break;
      case 'limit-step': await changeLimit(state.limit + Number(element.dataset.delta), true); break;
      case 'sync-connect': {
        const draft=readSyncDraft();
        if(!draft.address){ showSnack('请填写服务器地址和目录。'); document.getElementById('sync-address')?.focus(); break; }
        if(state.sync.busy) break;
        const saved=state.sync.connection;
        const sameServer=saved && saved.address===draft.address;
        const reuse=sameServer && saved.username===draft.username && saved.allowPlain===draft.allowPlain && saved.hasPassword && !draft.password;
        await runSync({...draft,password:reuse?null:draft.password,library:sameServer?saved.library:''});
        break;
      }
      case 'sync-now': if(state.sync.connection) await runSync(state.sync.connection,'','',false); break;
      case 'sync-auto': {
        if(state.sync.busy || !state.sync.connection) break;
        state.sync.auto=!state.sync.auto; state.sync.failures=0; localStorage.setItem(SYNC_AUTO_KEY,state.sync.auto?'1':'0');
        if(state.sync.auto){ state.sync.nextAt=Date.now()+1500; state.sync.error=null; }
        renderAll(false); showSnack(state.sync.auto?'已开启自动同步。':'已关闭自动同步，仍可手动同步。',{duration:3000});
        break;
      }
      case 'sync-edit': state.sync.editing=true; state.sync.error=null; state.sync.draft=syncFields(state.sync.connection||{}); renderAll(false); break;
      case 'sync-cancel-edit': state.sync.editing=false; state.sync.error=null; state.sync.draft=syncFields(state.sync.connection||{}); renderAll(false); break;
      case 'sync-disconnect': {
        if(state.sync.busy) break;
        askConfirm('断开同步？','服务器上的题库和这台电脑的题库都会保留，仅移除本机保存的连接。','断开',false,async()=>{
          try {
            await StorageBridge.syncClear();
            state.sync.connection=null; state.sync.pending=null; state.sync.auto=false; state.sync.editing=false; state.sync.error=null; state.sync.lastAt=0; state.sync.nextAt=0;
            state.sync.draft={address:'',username:'',password:'',allowPlain:false};
            localStorage.removeItem(SYNC_AUTO_KEY); localStorage.removeItem(SYNC_LAST_KEY);
            renderAll(false); showSnack('已断开同步，本机题库仍然保留。');
          } catch(error){ showSnack('无法断开同步：'+errorText(error)); }
        });
        break;
      }
      case 'sync-local': case 'sync-remote': {
        const pending=state.sync.pending;
        if(pending && !state.sync.busy) await runSync(pending.connection,action==='sync-local'?'local':'remote',pending.token,false);
        break;
      }
      case 'sync-dismiss': {
        state.sync.pending=null; state.sync.auto=false; state.sync.error=null;
        localStorage.setItem(SYNC_AUTO_KEY,'0'); renderAll(false);
        showSnack('已暂缓处理，自动同步已关闭。可稍后手动同步。'); break;
      }
      default: break;
    }
  }

  function bindSwipe() {
    const stage = $page.querySelector('.stage-media');
    if (!stage) return;
    let start = null;
    stage.addEventListener('pointerdown', event => {
      if (event.pointerType === 'pen' || !event.isPrimary || state.busy) return;
      start = {id:event.pointerId, x:event.clientX, y:event.clientY};
      try { event.target.setPointerCapture(event.pointerId); } catch (_) {}
    });
    stage.addEventListener('pointerup', event => {
      if (!start || start.id !== event.pointerId) return;
      const dx = event.clientX - start.x, dy = event.clientY - start.y;
      start = null;
      if (Math.hypot(dx,dy)>12) {
        const blockClick = event => { event.stopPropagation(); };
        stage.addEventListener('click',blockClick,{once:true,capture:true});
        setTimeout(()=>stage.removeEventListener('click',blockClick,true),250);
      }
      if (Math.abs(dx) >= 58 && Math.abs(dx) > Math.abs(dy) * 1.25) navigateRound(dx < 0 ? 1 : -1);
    });
    stage.addEventListener('pointercancel', () => { start = null; });
  }

  function editsPending() {
    return state.saving || state.mask?.saving || state.writer?.dirty || state.mask?.writer?.dirty;
  }
  function nativeWindowSetup() {
    if (!StorageBridge.native) return;
    const api = window.__TAURI__;
    if (!api.webviewWindow || !api.webviewWindow.getCurrentWebviewWindow) return;
    const current = api.webviewWindow.getCurrentWebviewWindow();
    current.onCloseRequested(event => {
      if (!editsPending()) return;
      event.preventDefault();
      if (state.saving || state.mask?.saving || $confirm.open) return;
      const message = state.mask ? '遮挡修改还没有保存，关闭后会丢失。' : '这次的笔迹还没有保存，关闭后会丢失。';
      askConfirm('关闭 Celinium？', message, '放弃并关闭', true, () => current.destroy());
    }).catch(error => showSnack('关闭提醒没有准备好：' + errorText(error)));
    current.onDragDropEvent(event => {
      if (!state.booted) return;
      const kind = event.payload.type;
      if (kind === 'enter' || kind === 'over') { $drop.hidden = false; }
      else if (kind === 'leave') { $drop.hidden = true; }
      else if (kind === 'drop') { $drop.hidden = true; importPaths(event.payload.paths || []); }
    }).catch(error => showSnack('拖入功能没有准备好：' + errorText(error)));
  }
  function browserDragSetup() {
    if (StorageBridge.native) return;
    window.addEventListener('dragover', event => { if (Array.from(event.dataTransfer?.types || []).includes('Files')) { event.preventDefault(); $drop.hidden = false; } });
    window.addEventListener('dragleave', event => { if (!event.relatedTarget) $drop.hidden = true; });
    window.addEventListener('drop', event => {
      if (!Array.from(event.dataTransfer?.types || []).includes('Files')) return;
      event.preventDefault(); $drop.hidden = true; importFiles(event.dataTransfer.files);
    });
  }
  function bindEvents() {
    document.getElementById('drop-icon').innerHTML = icon('plus');
    $mobile.innerHTML = Views.mobileHeader();
    toggleMenu(false,false);
    narrow.addEventListener('change',()=>toggleMenu(false,false));
    document.addEventListener('appearancechange',syncAppearance);
    document.addEventListener('pointerdown', event => {
      const button = event.target.closest('button');
      if (!button || button.disabled || event.button !== 0 || !Appearance.playing) return;
      const rect = button.getBoundingClientRect();
      button.style.setProperty('--press-x', (event.clientX-rect.left)+'px');
      button.style.setProperty('--press-y', (event.clientY-rect.top)+'px');
    });
    document.addEventListener('click', event => {
      const target = event.target.closest('[data-dialog-action],[data-action]');
      if (!target || target.disabled) return;
      const work = target.dataset.dialogAction ? handleDialogAction(target.dataset.dialogAction, target) : handleAction(target.dataset.action, target);
      Promise.resolve(work).catch(error => showSnack(errorText(error)));
    });
    $files.addEventListener('change', () => { importFiles($files.files); });
    $page.addEventListener('input', event => {
      if (event.target.id === 'library-search') {
        state.libraryQuery = event.target.value;
        const host = document.getElementById('library-grid-host');
        if (host) host.innerHTML = Views.libraryResults(state);
        const clear = $page.querySelector('.search-clear');
        if (clear) clear.hidden = !state.libraryQuery;
      } else if (event.target.id === 'limit-range') {
        const output = document.getElementById('limit-value');
        if (output) output.textContent = event.target.value;
        event.target.parentElement.style.setProperty('--fraction',(event.target.value-1)/199);
      } else if (event.target.id === 'sync-address' || event.target.id === 'sync-username' || event.target.id === 'sync-password') {
        state.sync.draft[event.target.id.slice(5)]=event.target.value;
      }
    });
    $page.addEventListener('change', event => {
      if (event.target.id === 'limit-range') changeLimit(event.target.value, true);
      else if (event.target.id === 'sync-allow-plain') state.sync.draft.allowPlain=event.target.checked;
    });
    document.addEventListener('keydown', event => {
      const editing = !!(event.target.closest && event.target.closest('input,textarea,select,[contenteditable="true"]'));
      const modifier = event.ctrlKey || event.metaKey;
      if (editsPending() && (event.key === 'F5' || (modifier && event.key.toLowerCase() === 'r'))) {
        event.preventDefault(); return;
      }
      if ($confirm.open || state.saving || state.mask?.saving || !state.booted) return;
      if ($viewer.open) {
        if (!modifier && ['+','=','-','0'].includes(event.key)) {
          event.preventDefault();
          zoomImage(event.key==='0'?0:zoomIndex+(event.key==='-'?-1:1));
        }
        return;
      }
      if (event.target.matches('[data-action="zoom"]') && ['Enter',' '].includes(event.key)) {
        event.preventDefault(); openViewer(event.target); return;
      }
      if (!$scrim.hidden) {
        if (event.key==='Escape') { event.preventDefault(); toggleMenu(false); }
        return;
      }
      if (!$dialog.open && modifier && event.key.toLowerCase()==='f') {
        event.preventDefault();
        if (state.booted) navigate('library',true);
        return;
      }
      if (editing) {
        if (event.key === 'Escape') event.target.blur();
        if (event.key === 'Enter' && !event.isComposing && event.target.closest('#sync-form')) {
          event.preventDefault(); document.querySelector('[data-action="sync-connect"]')?.click();
        }
        return;
      }
      const drawing = $dialog.open ? state.mask?.writer : state.writer;
      if (modifier && event.key.toLowerCase() === 'z' && drawing) {
        event.preventDefault(); drawing.undo(); return;
      }
      if ($dialog.open) return;
      if (state.writing) {
        if (event.key === 'Escape') { event.preventDefault(); exitWriting(); }
        return;
      }
      if (modifier && event.key.toLowerCase() === 'v' && StorageBridge.native) {
        event.preventDefault(); pasteFromClipboard(); return;
      }
      if (state.page !== 'review' || !state.round || state.busy || state.round.done.length >= state.round.total) return;
      if (event.key === ' ' || event.code === 'Space') {
        if (event.target.closest?.('button:focus-visible')) return;
        if (!state.revealed) { event.preventDefault(); revealCard(); }
      } else if (state.revealed && ['1','2','3'].includes(event.key)) {
        event.preventDefault(); gradeCard({1:'again',2:'good',3:'easy'}[event.key]);
      } else if (event.key === 'ArrowRight') { event.preventDefault(); navigateRound(1); }
      else if (event.key === 'ArrowLeft') { event.preventDefault(); navigateRound(-1); }
    });
    window.addEventListener('paste', event => {
      if (StorageBridge.native || state.writing || $dialog.open || $confirm.open || $viewer.open || !$scrim.hidden) return;
      const editing = event.target && event.target.closest && event.target.closest('input,textarea,[contenteditable="true"]');
      if (editing) return;
      const items = Array.from(event.clipboardData?.items || []);
      const images = items.filter(item => item.kind === 'file' && item.type.startsWith('image/')).map(item => item.getAsFile()).filter(Boolean);
      if (images.length) { event.preventDefault(); importFiles(images); }
    });
    if (!StorageBridge.native) window.addEventListener('beforeunload', event => {
      if (editsPending()) {event.preventDefault();event.returnValue = true;}
    });
    nativeWindowSetup();
    browserDragSetup();
    const resize = () => {
      if (state.writing) fitWriter(); else fitMedia();
      placeSnack();
    };
    window.addEventListener('resize',resize);
    const layoutObserver = new ResizeObserver(resize);
    layoutObserver.observe($page);
    layoutObserver.observe($dialog);
    layoutObserver.observe($snack);
    document.fonts.addEventListener('loadingdone',resize);
  }

  async function boot() {
    bindEvents();
    renderRail();
    window.addEventListener('focus', refreshDay);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) refreshDay(); });
    setInterval(refreshDay, 30000);
    if (StorageBridge.native) setInterval(pollInbox, 2000);
    await retryLoad();
    await initSync();
    if(StorageBridge.native) setInterval(autoSyncTick, 2000);
  }
  window.Celinium = {state, startRound, revealCard, gradeCard, undoGrade, navigate, openCardPreview, openMaskEditor};
  boot();
})();
