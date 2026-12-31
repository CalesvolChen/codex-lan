import test from 'node:test';
import assert from 'node:assert/strict';
import {selection,guardedSelection} from '../desktop/selection.mjs';
import {guestAllowed} from '../desktop/access.mjs';
const base={model:'one',effort:'low',fast:false};
const next={model:'two',effort:'high',fast:true};
test('desktop selection round trip, stale edit and independent threads',async()=>{
 const store=new Map();
 const manager={
  getConversationActionSettings:id=>({latestThreadSettings:store.get(id)}),
  getThreadListSummary:()=>({savedModelSettings:{model:'one',reasoningEffort:'low'}}),
  updateThreadSettingsForNextTurn:(id,data)=>{store.set(id,data)}
 };
 const run=(id,change)=>selection(manager,id,change,()=>true);
 assert.deepEqual(await run('a'),base);
 assert.deepEqual(await run('a',{...next,base}),{...next,conflict:false});
 assert.deepEqual(await run('a'),next);
 assert.deepEqual(await run('b'),base);
 assert.deepEqual(await run('a',{...base,base}),{...next,conflict:true});
 assert.deepEqual(await run('a',{...base,base:next}),{...base,conflict:false});
 assert.equal(store.get('a').serviceTier,'default');
});
test('read-only, denied and revoked access',async()=>{
 for(const level of [0,1,2]){
  assert.equal(guestAllowed('/selection',level,{}),level>=1);
  assert.equal(guestAllowed('/selection',level,{base:null}),level===2);
 }
 const manager={getConversationActionSettings:()=>({latestThreadSettings:base})};
 assert.ok((await selection(manager,'a',{...next,base},()=>false)).error);
});
test('delayed desktop snapshot is read back',async()=>{
 let value=base;
 const manager={getConversationActionSettings:()=>({latestThreadSettings:value}),
  updateThreadSettingsForNextTurn:(_,s)=>{setTimeout(()=>{value=s},20)}};
 assert.deepEqual(await selection(manager,'a',{...next,base},()=>true),{...next,conflict:false});
});
test('serialized selection handles unsupported desktop and revoked writes',async()=>{
 const run=(0,eval)('('+selection.toString()+')');
 assert.equal((await run({},'a',null,()=>true)).error,'unsupported');
 let reads=0,allowed=true;
 const manager={getConversationActionSettings(){reads++;return {latestThreadSettings:base}}};
 assert.equal((await run(manager,'a',{...next,base},()=>true)).error,'unsupported');
 manager.updateThreadSettingsForNextTurn=()=>{allowed=false};
 assert.equal((await run(manager,'a',{...next,base},()=>allowed)).error,'access');
 assert.equal(reads,2);
});

test('cold selection loads only for a write or missing summary and checks the live base',async()=>{
 const owner={cwd:'project'},change={...next,base};
 let loads=0,writes=0,live,summary=base;
 const call=async(id,turn,prompt)=>{
  if(prompt.prepareHistory){
   assert.equal(prompt.prepareHistory,owner);
   assert.equal(turn,'last');loads++;live??=base;return {ready:true};
  }
  if(!prompt.change)return live||summary||{error:'unavailable'};
  assert.ok(live);
  return selection({getConversationActionSettings:()=>({latestThreadSettings:live}),
   updateThreadSettingsForNextTurn:(_,data)=>{writes++;live=data}},id,prompt.change,()=>true);
 };
 const run=change=>guardedSelection({call,id:'a',owner,latest:()=> 'last',guard:()=>{},change});
 assert.deepEqual(await run(null),base);
 assert.equal(loads,0);
 assert.deepEqual(await run(change),{...next,conflict:false});
 assert.equal(writes,1);
 live={...base,effort:'medium'};
 assert.equal((await run(change)).conflict,true);
 assert.equal(writes,1);
 live=summary=null;
 assert.deepEqual(await run(null),base);
 assert.equal(loads,3);
});
test('failed resume, new turn or revocation never dispatches a model write',async()=>{
 for(const why of ['failed','changed','access','timeout']){
  let turn='old',calls=0;
  const run=()=>guardedSelection({id:'a',owner:{},change:{...next,base},latest:()=>turn,
   guard:()=>{if(why==='access')throw Error('revoked')},
   call:async(_,__,prompt)=>{
    calls++;assert.ok(prompt.prepareHistory);
    if(why==='changed')turn='new';
    if(why==='timeout')throw Error('timeout');
    return {ready:why!=='failed'};
   }});
  if(why==='access'||why==='timeout')await assert.rejects(run,/revoked|timeout/);
  else assert.equal((await run()).error,why==='changed'?'changed':'unavailable');
  assert.equal(calls,1);
 }
});

import {DatabaseSync} from 'node:sqlite';
import {selectionHistory} from '../desktop/selection.mjs';
test('sending requires complete live settings, never merge partial values or use a saved default',async()=>{
 const manager={getConversationActionSettings:()=>({latestThreadSettings:{model:'two'}}),
  getThreadListSummary:()=>({savedModelSettings:{model:'one',reasoningEffort:'low'}})};
 assert.equal((await selection(manager,'a',null,()=>true)).error,'unavailable');
 manager.getConversationActionSettings=()=>({});
 assert.equal((await selection(manager,'a',null,()=>true,true)).error,'unavailable');
 manager.getConversationActionSettings=()=>({latestThreadSettings:next});
 assert.equal((await selection(manager,'a',null,()=>true,true)).model,'two');
});
test('only confirmed changes attributed to a device; stale reads, failed writes and restarts',async()=>{
 const db=new DatabaseSync(':memory:'),log=selectionHistory(db),device={name:'Pad',id:'123456789'};
 const observe=(value,change=null)=>log.observe('a',device,change,async()=>value);
 await observe(base);
 let done;
 const stale=log.observe('a',device,null,()=>new Promise(resolve=>{done=resolve}));
 await observe({...next,conflict:false},{...next,base});
 done(base);await stale;
 await observe({error:'unavailable'});
 await observe(next);
 assert.equal(log.list('a').length,1);
 assert.equal(log.list('a')[0].source,'Pad · 12345');
 await observe({...base,conflict:true},{...next,base});
 const records=selectionHistory(db).list('a');
 assert.equal(records.length,2);
 assert.match(records[0].source,/来源未确认/);
 assert.deepEqual(records[0].before,next);
 assert.deepEqual(log.list('b'),[]);
 db.close();
});
