import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {workspace} from '../desktop/workspace.mjs';
import {watcher} from '../desktop/watch.mjs';

test('phone and tablet share reads by turn across list and watch snapshots',async()=>{
 const db=new DatabaseSync(':memory:');
 try{
  const phone=workspace(db),tablet=workspace(db);
  const page=(client,turn,status,flag)=>client.enrich({live:true,threads:[{id:'a',turn,status,activity:'idle'}]},{a:flag});
  const snapshot=async(turn,status,flag)=>{
   const watch=watcher(async()=>page(tablet,turn,status,flag));
   return (await watch('',()=>true)).rows[0].unread;
  };
  assert.equal(await snapshot('1','inProgress'),false);
  assert.equal(page(phone,'1','completed').threads[0].unread,true);
  assert.equal(await snapshot('1','completed'),true);
  phone.mark('a','seen','1|completed');
  assert.equal(await snapshot('1','completed'),false);
  assert.equal(await snapshot('2','inProgress',true),false);
  assert.equal(await snapshot('2','completed'),true);
  assert.equal(await snapshot('2','completed',false),false);
  assert.equal(page(phone,'2','completed').threads[0].unread,false);
 }finally{db.close()}
});

test('only idle completed unread results have a blue dot',()=>{
 const db=new DatabaseSync(':memory:');
 try{
  const w=workspace(db);
  const unread=(overrides={},flag)=>w.enrich({threads:[{id:'a',turn:'2',status:'completed',...overrides}]},{a:flag}).threads[0].unread;
  assert.equal(unread({turn:'1'}),false);
  for(const row of [{status:'inProgress'},{status:'failed'},{status:'interrupted'},{archived:true},
    {queued:1},{queueIssue:'paused'},...['running','approval','input','unknown'].map(activity=>({activity}))]){
   assert.equal(unread(row),false);
   assert.equal(unread(row,true),false);
  }
  assert.equal(unread(),true);
  assert.equal(unread({},false),false);
  assert.equal(unread(),false);
  assert.equal(unread({},true),true);
  assert.equal(unread({turn:'3',status:'inProgress'}),false);
  assert.equal(unread({turn:'3'}),true);
  w.mark('a','seen','3|completed');
  assert.equal(unread({turn:'3'}),false);
 }finally{db.close()}
});
