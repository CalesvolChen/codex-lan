import test from 'node:test';
import assert from 'node:assert/strict';
import {selection} from '../desktop/selection.mjs';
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
