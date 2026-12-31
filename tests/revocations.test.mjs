import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {randomUUID} from 'node:crypto';
import {queue} from '../desktop/queue.mjs';
import {revocations,stopRevoked} from '../desktop/revocations.mjs';
import {guestAllowed} from '../desktop/access.mjs';

const loss=[{device:'phone',project:'first',level:1}];
function setup(){
 const db=new DatabaseSync(':memory:'),claimed=new Set(),sent=[];
 const cur={turn:'a',activity:'idle',status:'completed'};
 const opts={claimed,state:async()=>cur,authorized:()=>true,deliver:async(id,turn,item)=>{sent.push(item.owner);return {turn:'b'}}};
 const jobs=queue(db,opts);
 const h=revocations(db,jobs,{byId:id=>({name:id})});
 const action=(op,owner='admin',id='chat',project='first',key)=>jobs.action(id,{op,revision:jobs.action(id,{}).revision,request:randomUUID(),text:owner,turn:'a',key},owner,cur,project);
 return {db,jobs,opts,h,action,sent};
}
test('guest queue is limited to own view and adding text with write access',()=>{
 for(const op of ['take','resume','pause','move','drop','edit'])assert.equal(guestAllowed('/queue',2,{op}),false);
 for(const level of [0,1,2])for(const b of [{mine:true},{op:'add'}])assert.equal(guestAllowed('/queue',level,b),level===2);
 const {action,jobs}=setup();
 action('add','phone');action('add','admin');
 assert.deepEqual(jobs.mine('chat','phone').items.map(x=>x.text),['phone']);
});
test('revocation survives restart, scopes to project and requires explicit takeover',async()=>{
 const {jobs,db,action,h,opts,sent}=setup();
 const key=action('add','phone').items[0].key;
 action('add','phone','else','second');
 const plan=h.plan(loss,[]);
 assert.equal(plan.impact.queued,1);
 assert.equal(jobs.action('chat',{}).paused,false);
 plan.commit();
 assert.equal(action('resume'),null);
 assert.equal(action('take','admin','chat','second',key),null);
 await queue(db,opts).tick();
 assert.deepEqual(sent,['phone']);
 assert.equal(jobs.mine('chat','phone').items.length,0);
 assert.equal(action('take','admin','chat','first',key).paused,false);
 await jobs.tick();
 assert.deepEqual(sent,['phone','admin']);
});
test('stop mode cancels only matching messages and never interrupts a different turn',async()=>{
 const {jobs,action,h}=setup();
 action('add','phone');action('add','other');
 const rows=['running','approval','input','running'].map((activity,i)=>({activity,id:String(i),turn:'a',projectKey:'first'}));
 for(const row of rows)h.started(row.id,row.turn,row.id==='3'?'other':'phone');
 const p=h.plan(loss,rows);
 assert.equal(p.impact.approval,1);assert.equal(p.impact.input,1);assert.equal(p.impact.running,1);
 const calls=[];
 const result=await stopRevoked(p.commit(true),{claimed:new Set(['2']),current:id=>({turn:id==='1'?'b':'a',status:'inProgress'}),interrupt:async id=>{calls.push(id);return {ok:true}}});
 assert.deepEqual(calls,['0']);assert.equal(result.unconfirmed,2);
 assert.equal(h.label(rows[1]),'phone');assert.equal(h.label({...rows[1],turn:'b'}),undefined);
 assert.deepEqual(jobs.action('chat',{}).items.map(x=>x.text),['other']);
});
test('revocation during delivery cannot resurrect cancelled tail items',async()=>{
 const {action,h,db,opts}=setup();
 action('add','admin');action('add','phone');
 const q=queue(db,{...opts,deliver:async()=>{h.plan(loss,[]).commit(true);return {turn:'b'}}});
 await q.tick();assert.equal(q.action('chat',{}).items.length,0);
});
test('in-flight message is held for inspection on uncertain delivery',async()=>{
 const {action,h,db,opts}=setup();
 action('add','phone');
 const q=queue(db,{...opts,deliver:async(id,turn,item)=>{
  const p=h.plan(loss,[]);assert.ok(p.impact.uncertain);p.commit(true);
  assert.equal(q.valid(id,item.key),false);throw Error('not dispatched');
 }});
 await q.tick();assert.equal(q.action('chat',{}).held,true);
});
