'use strict';
// Review dates are local calendar days. Noon avoids most daylight-saving boundaries.
const Review = (() => {
  function date(d = new Date()) {
    return [d.getFullYear(), String(d.getMonth() + 1).padStart(2,'0'), String(d.getDate()).padStart(2,'0')].join('-');
  }
  function add(day, n) {
    const d = new Date(day + 'T12:00:00');
    d.setDate(d.getDate() + n);
    return date(d);
  }
  const fields = ['due','interval','ease','reps','lapses','last','lastGrade'];
  const progress = card => Object.fromEntries(fields.map(key => [key,card[key]]));
  function rate(card, grade, today=date()) {
    const p = progress(card);
    if (grade === 'again') {
      p.ease = Math.max(1.3, Math.round((p.ease - .2) * 100) / 100);
      p.reps = 0;
      p.interval = 0;
      p.lapses++;
    } else if (grade === 'good' || grade === 'easy') {
      const easy = grade === 'easy';
      const interval = Math.round(p.interval * p.ease * (easy ? 1.3 : 1));
      p.interval = p.reps === 0 ? (easy ? 3 : 1) : Math.min(easy ? 365 : 180, Math.max(easy ? 4 : 2, interval));
      p.reps++;
    } else throw new Error('评分无效');
    return {...p, due:add(today,p.interval), last:today, lastGrade:grade};
  }
  function due(cards, today=date()) {
    return Object.keys(cards).filter(k => cards[k].due <= today).sort((a,b) =>
      cards[a].due.localeCompare(cards[b].due) || cards[b].lapses - cards[a].lapses || a.localeCompare(b));
  }
  function start(cards,limit,today=date(),skip=[]) {
    const queue = due(cards,today).filter(k=>!skip.includes(k)).slice(0,limit);
    return {queue, total:queue.length, index:0, repeats:{}, done:[], day:today};
  }
  // Keep the active round local, but drop cards removed or rescheduled by a peer.
  function afterSync(round,cards,limit,today=date()) {
    if (round) {
      const exists=key=>Object.hasOwn(cards,key);
      const queue=round.queue.filter(key=>exists(key) && cards[key].due<=today);
      const done=round.done.filter(exists);
      if (queue.length || done.length) {
        const index=Math.max(0,queue.indexOf(round.queue[round.index]));
        const repeats=Object.fromEntries(Object.entries(round.repeats || {}).filter(([key])=>queue.includes(key)));
        return {...round,queue,done,index,repeats,total:queue.length+done.length};
      }
    }
    const nextRound=start(cards,limit,today);
    return nextRound.total?nextRound:null;
  }
  function next(round,grade) {
    const queue = [...round.queue];
    const repeats = {...round.repeats};
    const done = [...round.done];
    const [key] = queue.splice(round.index,1);
    if (grade === 'again' && (repeats[key] || 0) < 2) {
      repeats[key] = (repeats[key] || 0) + 1;
      queue.push(key);
    } else done.push(key);
    return {...round,queue,done,repeats,index:round.index >= queue.length ? 0 : round.index};
  }
  function stats(cards, today=date()) {
    const all = Object.values(cards);
    const days = Array.from({length:7}, (_,i) => add(today,i+1));
    return {total:all.length, due:due(cards,today).length, studied:all.filter(c=>c.last===today).length,
      upcoming:days.map(day=>({day,count:all.filter(c=>c.due===day).length})),
      hardest:Object.keys(cards).filter(k=>cards[k].lapses>0).sort((a,b)=>cards[b].lapses-cards[a].lapses).slice(0,5)};
  }
  return {date, add, progress, rate, due, start, afterSync, next, stats};
})();
if (typeof module !== 'undefined') module.exports = Review;
