import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {createHash} from 'node:crypto';
import {deliveries} from '../desktop/health.mjs';
import {recovery} from '../desktop/send-recovery.mjs';
import {guardedFollowUp} from '../desktop/follow-up.mjs';

function setup(prompt='hello'){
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
 open().watch('key','thread',{text:prompt,items:[]});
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
test('recover across trailing LF, CRLF and CR on either side without changing the prompt',()=>{
 for(const [sent,stored] of [['正文','正文\n'],['hello\r\n','hello'],['A\nB\r','A\nB\n\n'],['x \n','x \r\n']]){
  const {db,add,query}=setup(sent);
  add(stored);
  assert.deepEqual(query(),{state:'delivered',turn:'turn2'});
  db.close();
 }
});
test('keep leading and internal line breaks, spaces, tabs and images significant',()=>{
 for(const text of ['\nhello','hel\nlo','hello \n','hello\t',' hello']){
  const {db,add,query}=setup('hello\n');
  add(text);
  assert.equal(query().state,'pending');db.close();
 }
 const {db,add,query}=setup();
 add('hello\n',{images:['file']});
 assert.equal(query().state,'pending');db.close();
});
test('preserve exact matches for pending probes written before normalization',()=>{
 const {db,add,query}=setup();
 const legacy=createHash('sha256').update(JSON.stringify(['hello\n',[]])).digest('hex');
 db.prepare('UPDATE send_probe SET digest=?').run(legacy);
 add('hello\n');
 assert.equal(query().state,'delivered');db.close();
});
test('failed capture stops before dispatch',async()=>{
 let calls=0;
 const result=await guardedFollowUp({call:async()=>{calls++;return {ready:true}},valid:()=>true,beforeSend(){throw Error()}});
 assert.equal(calls,1);assert.equal(result.blocked,'unavailable');
});
