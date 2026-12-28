'use strict';
const test = require('node:test'), assert = require('node:assert/strict');
const Review = require('../ui/schedule.js');
const card = (overrides={}) => ({due:'2026-12-27',interval:0,ease:2.5,reps:0,lapses:0,last:null,lastGrade:null,...overrides});
test('forgot lowers ease, resets reps and returns today',()=>{
  const p=Review.rate(card({reps:3,interval:12}),'again','2026-12-27');
  assert.equal(p.ease,2.3);assert.equal(p.reps,0);assert.equal(p.interval,0);assert.equal(p.lapses,1);assert.equal(p.due,'2026-12-27');assert.equal(p.lastGrade,'again');
});
test('ease never falls below 1.3 after repeated forgetting',()=>{
  let p=card({ease:1.5});
  for(let i=0;i<8;i++)p=Review.rate(p,'again','2026-12-27');
  assert.equal(p.ease,1.3);assert.equal(p.lapses,8);assert.equal(p.due,'2026-12-27');
});
test('first good and first easy use the specified starting intervals',()=>{
  const good=Review.rate(card(),'good','2026-12-27'),easy=Review.rate(card(),'easy','2026-12-27');
  assert.deepEqual([good.interval,good.reps,good.due],[1,1,'2026-12-28']);
  assert.deepEqual([easy.interval,easy.reps,easy.due],[3,1,'2026-12-30']);
});
test('successful review multiplies interval by ease and preserves ease',()=>{
  assert.equal(Review.rate(card({reps:1,interval:1}),'good','2026-12-27').interval,3); // 2.5 rounds up
  assert.equal(Review.rate(card({reps:2,interval:3}),'good','2026-12-27').interval,8);
  assert.equal(Review.rate(card({reps:2,interval:4}),'easy','2026-12-27').interval,13);
  const p=Review.rate(card({reps:1,interval:1,ease:1.3}),'good','2026-12-27');assert.equal(p.ease,1.3);assert.equal(p.interval,2);
});
test('intervals clamp to the declared limits',()=>{
  assert.equal(Review.rate(card({reps:6,interval:100,ease:2.5}),'good','2026-12-27').interval,180);
  assert.equal(Review.rate(card({reps:9,interval:150,ease:2.5}),'easy','2026-12-27').interval,365);
  assert.equal(Review.rate(card({reps:1,interval:1,ease:1.3}),'good','2026-12-27').interval,2);
});
test('calendar intervals cross month and year boundaries',()=>{
  assert.equal(Review.add('2026-12-31',1),'2027-01-01');assert.equal(Review.add('2028-02-28',1),'2028-02-29');assert.equal(Review.add('2027-02-28',1),'2027-03-01');
  assert.equal(Review.rate(card({due:'2026-12-30'}),'easy','2026-12-30').due,'2027-01-02');
});
test('due ordering and single-round limit follow the specification',()=>{
  const cards={z:card({due:'2026-12-27',lapses:1}),a:card({due:'2026-12-27',lapses:3}),b:card({due:'2026-12-25',lapses:0}),c:card({due:'2026-12-26',lapses:4}),future:card({due:'2026-12-28'})};
  assert.deepEqual(Review.due(cards,'2026-12-27'),['b','c','a','z']);
  const round=Review.start(cards,3,'2026-12-27');assert.deepEqual(round.queue,['b','c','a']);assert.equal(round.total,3);assert.equal(round.index,0);
});
test('again requeues at tail at most twice then closes the round',()=>{
  let round=Review.start({one:card()},20,'2026-12-27');
  let r=Review.next(round,'again');assert.deepEqual(r.queue,['one']);assert.deepEqual(r.done,[]);assert.equal(r.repeats.one,1);assert.equal(r.index,0);
  r=Review.next(r,'again');assert.deepEqual(r.queue,['one']);assert.deepEqual(r.done,[]);assert.equal(r.repeats.one,2);
  r=Review.next(r,'again');assert.deepEqual(r.queue,[]);assert.deepEqual(r.done,['one']);assert.equal(r.index,0);
  round=Review.start({a:card(),b:card()},20,'2026-12-27');
  r=Review.next(round,'again');assert.deepEqual(r.queue,['b','a']);r=Review.next(r,'good');assert.deepEqual(r.queue,['a']);assert.deepEqual(r.done,['b']);r=Review.next(r,'good');assert.deepEqual(r.queue,[]);assert.deepEqual(r.done,['b','a']);
});
test('grading is pure and does not mutate cards or round snapshots',()=>{
  const original=card(),round=Review.start({a:original},20,'2026-12-27');const copy=structuredClone(round);Review.rate(original,'again','2026-12-27');Review.next(round,'again');assert.deepEqual(original,card());assert.deepEqual(round,copy);
});
test('statistics distinguish reviewed today from future due cards',()=>{
  const cards={a:card({due:'2026-12-27',last:'2026-12-27',lapses:2}),b:card({due:'2026-12-28',lapses:5}),c:card({due:'2026-12-28',lapses:1}),d:card({due:'2026-12-28',last:'2026-12-27'}),e:card({due:'2027-01-04'})};
  const s=Review.stats(cards,'2026-12-27');assert.equal(s.total,5);assert.equal(s.due,1);assert.equal(s.studied,2);assert.equal(s.upcoming.length,7);assert.deepEqual(s.upcoming.slice(0,2).map(x=>x.count),[3,0]);assert.equal(s.upcoming.at(-1).day,'2027-01-03');assert.deepEqual(s.hardest,['b','a','c']);
});
test('invalid grades are rejected',()=>assert.throws(()=>Review.rate(card(),'perfect')));
test('sync removes remotely graded and deleted cards from the active queue',()=>{
  const today='2026-12-27';
  const cards={a:card(),b:card(),c:card(),d:card(),e:card()};
  const before={...Review.start(cards,5,today),queue:['a','b','c','d'],index:2,repeats:{a:2,c:1},done:['e']};
  cards.a=Review.rate(cards.a,'easy',today);
  delete cards.b;
  const result=Review.afterSync(before,cards,5,today);
  assert.deepEqual(result.queue,['c','d']);assert.equal(result.queue[result.index],'c');
  assert.deepEqual(result.done,['e']);assert.equal(result.total,3);assert.deepEqual(result.repeats,{c:1});
  assert.equal(Review.afterSync(before,{a:cards.a},5,today),null);
  assert.deepEqual(Review.afterSync(before,{a:cards.a,z:card()},5,today).queue,['z']);
});
