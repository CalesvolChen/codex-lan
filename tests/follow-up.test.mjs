import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {deliveries} from '../desktop/health.mjs';
import {guardedFollowUp,prepareHistory,historyGate} from '../desktop/follow-up.mjs';

function fixture({attached=false,latest='previous',resume,dispatch,valid=()=>true,authorized=()=>true}={}){
 const calls=[];
 const manager={
  getCachedConversationMetadata:async id=>{
   assert.equal(id,'thread');
   return attached?{historyAttached:true,latestTurnId:latest}:null;
  },
  resumeConversation:async args=>{
   calls.push('resume');
   assert.equal(args.intent,'view');
   assert.equal(args.preserveServerConfiguration,true);
   assert.deepEqual(args.workspaceRoots,['workspace']);
   if(resume)return resume();
   attached=true;
   return {status:'ready'};
  }
 };
 const owner={account:'a',user:'u',cwd:'workspace'};
 const prompt={text:'local fixture',items:[{type:'mock'}],model:'test'};
 const call=async(id,previous,p)=>{
  if(p.prepareHistory){
   assert.deepEqual(p,{prepareHistory:owner});
   return prepareHistory(manager,id,previous,owner.cwd,authorized);
  }
  calls.push('dispatch');
  assert.deepEqual(p,{...prompt,followUpOwner:owner});
  return dispatch?dispatch():{turn:'next'};
 };
 return {calls,send:()=>guardedFollowUp({call,id:'thread',previous:'previous',owner,valid,prompt})};
}

test('cold history resumes once with no prompt, warm history skips resume',async()=>{
 for(const attached of [true,false]){
  const f=fixture({attached});
  assert.deepEqual(await f.send(),{turn:'next'});
  assert.deepEqual(f.calls,attached?['dispatch']:['resume','dispatch']);
 }
});
test('refuse a stale, unavailable, unauthorized or superseded target before dispatch',async()=>{
 for(const [args,reason] of [
  [{latest:'updated'},'changed'],[{attached:true,latest:'updated'},'changed'],
  [{valid:()=>false},'changed'],[{authorized:()=>false},'access'],
  [{resume:()=>({status:'not-ready'})},'unavailable'],
  [{resume:()=>({status:'ready'})},'unavailable'],
  [{resume:()=>{throw Error('timeout')}},'connection']
 ]){
  const f=fixture(args);
  assert.deepEqual(await f.send(),{blocked:reason});
  assert(!f.calls.includes('dispatch'));
 }
});
test('revocation while resuming prevents dispatch even after a ready result',async()=>{
 let remaining=2;
 const f=fixture({authorized:()=>remaining-->0});
 assert.deepEqual(await f.send(),{blocked:'access'});
 assert.deepEqual(f.calls,['resume']);
});

test('a late send failure stays pending and must never be replayed',async()=>{
 const f=fixture({dispatch:()=>{throw Error('timeout')}});
 await assert.rejects(f.send(),/timeout/);
 assert.deepEqual(f.calls,['resume','dispatch']);
 const race=fixture({dispatch:()=>({error:'target mismatch'})});
 assert.deepEqual(await race.send(),{blocked:'changed'});
 assert.equal(race.calls.length,2);
});
test('refusal reasons are scoped to matching device and never override success or pending',()=>{
 const db=new DatabaseSync(':memory:');
 db.exec('CREATE TABLE sent(id TEXT PRIMARY KEY,stamp TEXT,result TEXT)');
 const d=deliveries(db);
 d.begin('one','stamp','owner',false);
 d.notSent('one','other','connection');
 assert.equal(d.status('one','owner').state,'pending');
 d.notSent('one','owner','changed');
 assert.equal(d.status('one','owner').reason,'changed');
 assert.deepEqual(d.status('one','other'),{state:'unknown'});
 d.begin('two','stamp','owner',false);
 db.exec("UPDATE sent SET result='turn' WHERE id='two'");
 d.notSent('two','owner','changed');
 assert.equal(d.status('two','owner').state,'delivered');
 db.close();
});

test('cold history gate resumes once, preserves settings and checks the turn before dispatch',async()=>{
 let attached=false,resumes=0;
 const manager={
  getCachedConversationMetadata:()=>({historyAttached:attached,latestTurnId:'last'}),
  resumeConversation:async args=>{
   assert.deepEqual(args,{conversationId:'thread',intent:'view',workspaceRoots:['project'],
    model:null,reasoningEffort:null,collaborationMode:null,preserveServerConfiguration:true});
   attached=true;resumes++;return {status:'ready'};
  }
 };
 const call=(id,previous,prompt)=>prepareHistory(manager,id,previous,prompt.prepareHistory.cwd,()=>true);
 const gate=()=>historyGate({call,id:'thread',previous:'last',owner:{cwd:'project'},
  current:()=>true,status:'completed',latest:()=>({turn:'last',status:'completed'})});
 assert.equal(await gate(),200);
 assert.equal(await gate(),200);
 assert.equal(resumes,1);
});
test('cold history never continues after a timeout, revoked access or changed turn or status',async()=>{
 for(const why of ['timeout','revoked','turn','status','denied','missing','stale']){
  let valid=true;
  const row={turn:'last',status:'inProgress'};
  const code=await historyGate({id:'thread',previous:'last',owner:{cwd:'project'},
   current:()=>valid,latest:()=>row,status:'inProgress',call:async()=>{
    if(why==='timeout')throw Error('timeout');
    if(why==='revoked')valid=false;
    if(why==='turn')row.turn='next';
    if(why==='status')row.status='completed';
    if(why==='denied')return {blocked:'access'};
    if(why==='missing')return {blocked:'unavailable'};
    if(why==='stale')return {blocked:'changed'};
    return {ready:true};
   }});
  assert.equal(code,{timeout:412,revoked:403,turn:409,status:409,denied:403,missing:412,stale:409}[why]);
 }
});
