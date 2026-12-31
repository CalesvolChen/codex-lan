import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {turnFlow} from '../desktop/turn-flow.mjs';
import {historyDelta} from '../desktop/coordination.mjs';

function fixture(){
 const db=new DatabaseSync(':memory:');
 db.exec('CREATE TABLE thread_items(thread_id,turn_id,rollout_ordinal,created_at_ms,item_type)');
 const insert=db.prepare('INSERT INTO thread_items VALUES (?,?,?,?,?)');
 let pos=0;
 function add(type,turn='t'){insert.run('chat',turn,++pos,pos,type);}
 add('userMessage');add('agentMessage');
 return {db,add,read:finalId=>turnFlow(db,'chat',[{turnId:'t',pos:2,finalId}])};
}

test('resuming a persistent answer invalidates the cached row before another reply arrives',()=>{
 const {db,add,read}=fixture();
 const page=()=>historyDelta({messages:[read().get(2)]},{});
 add('commandExecution','other');
 assert.equal(read().get(2).progress,undefined);
 const cached=page();
 add('mcpToolCall');
 assert.equal(read().get(2).progress,true);
 assert.notEqual(page().messageTag,cached.messageTag);
 add('commandExecution');add('agentMessage');
 assert.equal(read().get(6).commands,1);
 assert.equal(read().get(6).progress,undefined);
 db.close();
});

test('older pages demote intermediate answers and preserve timing on the last answer',()=>{
 const {db,add,read}=fixture();
 for(let i=0;i<41;i++)add('agentMessage');
 add('commandExecution');
 const flow=read('done');
 assert.equal(flow.get(2).progress,true);
 assert.equal(flow.get(42).progress,true);
 assert.equal(flow.get(43).progress,undefined);
 assert.equal(flow.get(43).workMs,42);
 assert.equal(flow.get(2).flowEnd,43);
 assert.equal(flow.get(1).progress,undefined);
 db.close();
});
