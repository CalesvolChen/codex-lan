import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {tasks} from '../desktop/workspace.mjs';
import {guestAllowed} from '../desktop/access.mjs';
import {safe} from '../desktop/library.mjs';

test('timeline defers structured tool payloads, detail reads only the selected entry',()=>{
 const db=new DatabaseSync(':memory:');
 try{
  db.exec('create table thread_items(thread_id,rollout_ordinal,item_type,item_json)');
  const put=db.prepare('insert into thread_items values(?,?,?,?)');
  put.run('t',1,'commandExecution',JSON.stringify({type:'commandExecution',command:'demo'}));
  put.run('t',2,'mcpToolCall',JSON.stringify({type:'mcpToolCall',tool:'chart',status:'completed',
   result:{structuredContent:{label:'detail-only'},content:[{type:'image',mimeType:'image/png',data:'AA=='}]}}));
  const get=b=>tasks((_,fn)=>fn(db),{id:'t'},b).steps;
  const list=get({compact:true});
  assert.equal(list.length,2);
  assert.equal(list[0].deferred,true);
  assert.equal(list[0].title,'chart');
  assert.equal(list[0].body,undefined);
  assert.equal(list[0].assets,undefined);
  const detail=get({detail:true,before:3});
  assert.equal(detail.length,1);
  assert.match(detail[0].body,/detail-only/);
  assert.equal(detail[0].assets[0].size,1);
  assert.deepEqual(detail[0],get({})[0]);
 }finally{db.close()}
});

test('removed developer routes cannot be used by collaborators, preview remains readable',()=>{
 for(const level of [0,1,2])assert.equal(guestAllowed('/workbench',level,{}),false);
 assert.equal(guestAllowed('/review',1,{}),true);
 assert.equal(guestAllowed('/handoff',1,{}),false);
 assert.equal(guestAllowed('/handoff',2,{}),true);
 for(const name of ['.env','api-key.txt','credentials.json','id_rsa','server.pem','../example'])assert.equal(safe(name),false);
});
