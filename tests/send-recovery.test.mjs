import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {deliveries} from '../desktop/health.mjs';
import {recovery} from '../desktop/send-recovery.mjs';
import {guardedFollowUp} from '../desktop/follow-up.mjs';

function setup(){
 const db=new DatabaseSync(':memory:');
 db.exec('CREATE TABLE sent(id TEXT PRIMARY KEY,stamp TEXT,result TEXT);CREATE TABLE thread_items(thread_id,turn_id,item_type,rollout_ordinal,created_at_ms,item_json)');
 const receipts=deliveries(db);
 receipts.begin('key','stamp','owner',false);
 const open=(visible=true)=>recovery(db,fn=>fn(db),()=>visible);
 let pos=0;
 function add(text,{id='thread',at=Date.now(),type='userMessage',images=[]}={}){
  db.prepare('INSERT INTO thread_items VALUES(?,?,?,?,?,?)').run(id,'turn'+(++pos),type,pos,at,JSON.stringify({content:[{type:'text',text},...images.map(path=>({type:'localImage',path}))]}));
 }
 add('hello');
 open().watch('key','thread',{text:'hello',items:[]});
 const query=(device='owner',visible=true)=>open(visible).resolve('key',receipts.status('key',device));
 return {db,query,add,receipts};
}
test('recover a lost response after reopening without dispatch, scoped to device and thread',()=>{
 const {db,add,query,receipts}=setup();
 assert.equal(query().state,'pending');
 add('hello',{id:'other'});add('hello',{type:'agentMessage'});
 assert.equal(query().state,'pending');
 add('hello');
 assert.equal(query('other').state,'unknown');
 assert.equal(query('owner',false).state,'pending');
 assert.deepEqual(query(),{state:'delivered',turn:'turn4'});
 assert.equal(receipts.status('key','owner').turn,'turn4');
 assert.equal(db.prepare('SELECT count(*) n FROM send_probe').get().n,0);
 db.close();
});
test('ignore stale, late, partial and different attachment matches, and later duplicates',()=>{
 for(const [text,opts] of [['hello',{at:1}],['hello',{at:Date.now()+100000}],['hello!',{}],['hello',{images:['file']}]]){
  const {db,add,query}=setup();
  add(text,opts);add('hello');
  assert.equal(query().state,'pending');db.close();
 }
});
test('failed capture stops before dispatch',async()=>{
 let calls=0;
 const result=await guardedFollowUp({call:async()=>{calls++;return {ready:true}},valid:()=>true,beforeSend(){throw Error()}});
 assert.equal(calls,1);assert.equal(result.blocked,'unavailable');
});
